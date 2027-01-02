"""Check the ordinary core build and a separate consumer of its published API."""

from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MVN = [str(ROOT / "mvnw"), "-B", "-ntp"]
NS = "{http://maven.apache.org/POM/4.0.0}"
ET.register_namespace("", NS[1:-1])

CORE = """package de.neitzel.core.commandline;

class CoreProbe {
    void read(ArgumentProvider provider) {
        if (provider.hasNext()) {
            %s
        }
    }
}
"""

CONSUMER = """import de.neitzel.core.commandline.ArgumentProvider;
import de.neitzel.core.config.Configuration;
import de.neitzel.core.desktop.ForegroundDetector.Snapshot;
import de.neitzel.core.util.RegionalizationMessage;
import de.neitzel.core.util.Strings;
import java.util.Locale;
import org.jspecify.annotations.NullMarked;

@NullMarked
class Consumer extends Configuration {
    void read(ArgumentProvider provider, Snapshot snapshot, RegionalizationMessage messages, String text) {
        if (provider.hasNext()) {
            %s
        }
        %s
        Strings.expandEnvironmentVariablesIn(text).length();
        Strings.truncate(text, 4).length();
        getStringPropertyWithoutQuotesWithEnv("key", "fallback").length();
        messages.getFormattedMessage("key", "fallback").length();
        %s
    }
}
"""


def expect_rejection(command, directory, source, expressions):
    """Distinguish a checker finding at the probe from an unrelated Maven failure."""
    result = subprocess.run(command, cwd=directory, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True)
    if result.returncode == 0:
        raise SystemExit(f"NullAway accepted unsafe dereferences in {source.name}")
    for expression in expressions:
        pattern = re.escape(source.name) + r".*\[NullAway\].*" + re.escape(expression) + ".*"
        diagnostic = re.search(pattern, result.stdout)
        if not diagnostic:
            raise SystemExit(result.stdout + f"\nExpected a NullAway diagnostic for {expression}")
        print(diagnostic.group(), flush=True)


def check_core(directory):
    """Use the unmodified reactor POMs and the package's own nullness default."""
    for name in ("pom.xml", "lombok.config", "pmd-ruleset.xml"):
        shutil.copyfile(ROOT / name, directory / name)
    # Maven discovers all modules even when -pl selects only core.
    for module in ET.parse(directory / "pom.xml").findall(f"{NS}modules/{NS}module"):
        folder = directory / module.text
        folder.mkdir(parents=True)
        shutil.copyfile(ROOT / module.text / "pom.xml", folder / "pom.xml")
    shutil.copytree(ROOT / "core/src", directory / "core/src")
    source = directory / "core/src/main/java/de/neitzel/core/commandline/CoreProbe.java"
    command = MVN + ["-pl", "core", "clean", "compile"]
    source.write_text(CORE % "provider.peek().length();", encoding="utf-8")
    # verifies: CORE-11/C
    expect_rejection(command, directory, source, ["provider.peek()"])
    source.write_text(CORE % """String token = provider.peek();
            if (token != null) token.length();""", encoding="utf-8")
    subprocess.run(command, cwd=directory, check=True)
    source.unlink()
    subprocess.run(MVN + ["-pl", "core", "clean", "verify"], cwd=directory, check=True)


def prepare(directory, reactor):
    """Stage the parent, core POM and fresh JAR without installing into the user's repository."""
    core = reactor / "core"
    model = ET.parse(core / "pom.xml")
    project = model.getroot()
    parent = project.find(NS + "parent")
    version = parent.findtext(NS + "version")
    group = parent.findtext(NS + "groupId")
    parent_id = parent.findtext(NS + "artifactId")
    artifacts = directory / "repo" / group.replace(".", "/")
    for name, folder in [(parent_id, reactor), ("core", core)]:
        target = artifacts / name / version
        target.mkdir(parents=True)
        shutil.copyfile(folder / "pom.xml", target / f"{name}-{version}.pom")
    jar = f"core-{version}.jar"
    shutil.copyfile(core / "target" / jar, artifacts / "core" / version / jar)

    ET.SubElement(parent, NS + "relativePath")
    project.find(NS + "artifactId").text = "nullaway-consumer"
    build = project.find(NS + "build")
    compiler = build.find(f"{NS}plugins/{NS}plugin[{NS}artifactId='maven-compiler-plugin']")
    project.remove(build)
    dependencies = project.find(NS + "dependencies")
    dependencies.clear()
    dependency = ET.SubElement(dependencies, NS + "dependency")
    for key, value in [("groupId", group), ("artifactId", "core"), ("version", version)]:
        ET.SubElement(dependency, NS + key).text = value
    model.write(directory / "pom.xml", encoding="utf-8")
    return model, compiler


def check_consumer(directory, reactor):
    """First compile without a checker, then explicitly opt in to core's compiler settings."""
    model, compiler = prepare(directory, reactor)
    source = directory / "src/main/java/Consumer.java"
    source.parent.mkdir(parents=True)
    command = MVN + [f"-Dmaven.repo.local={directory / 'repo'}",
                     f"-Dmaven.repo.local.tail={Path.home() / '.m2/repository'}",
                     "clean", "compile"]
    optional_text = (
        "Strings.expandEnvironmentVariables(text)",
        "Strings.limitCharNumber(text, 4)",
        'getStringPropertyWithEnv("key", null)',
        'messages.getMessage("key", null)',
    )
    source.write_text(CONSUMER % ("provider.peek().toLowerCase(Locale.ROOT);",
                                  "snapshot.window().id();",
                                  "\n        ".join(f"{expression}.length();" for expression in optional_text)),
                      encoding="utf-8")
    subprocess.run(command, cwd=directory, check=True)
    build = ET.SubElement(model.getroot(), NS + "build")
    ET.SubElement(build, NS + "plugins").append(compiler)
    model.write(directory / "pom.xml", encoding="utf-8")
    # verifies: CORE-01/C CORE-11/B CORE-14/D
    expect_rejection(command, directory, source, ["provider.peek()", "snapshot.window()", *optional_text])
    guarded = "\n        ".join(
        f"String optional{index} = {expression};\n"
        f"        if (optional{index} != null) optional{index}.length();"
        for index, expression in enumerate(optional_text)
    )
    source.write_text(CONSUMER % ("""String token = provider.peek();
            if (token != null) token.toLowerCase(Locale.ROOT);""",
                                  """var window = snapshot.window();
        if (window != null) window.id();""", guarded), encoding="utf-8")
    subprocess.run(command, cwd=directory, check=True)


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as reactor, tempfile.TemporaryDirectory() as consumer:
        check_core(Path(reactor))
        check_consumer(Path(consumer), Path(reactor))
