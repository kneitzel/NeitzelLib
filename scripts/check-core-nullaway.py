"""Build core from source and check its nullness contract in a marked consumer."""

from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
NS = "{http://maven.apache.org/POM/4.0.0}"
ET.register_namespace("", NS[1:-1])

SOURCE = """import de.neitzel.core.commandline.ArgumentProvider;
import de.neitzel.core.desktop.ForegroundDetector.Snapshot;
import java.util.Locale;
import org.jspecify.annotations.NullMarked;

@NullMarked
class Consumer {
    void read(ArgumentProvider provider, Snapshot snapshot) {
        if (provider.hasNext()) {
            %s
        }
        %s
    }
}
"""


def prepare(directory):
    """Stage only the published inputs and reuse the exact checker profile."""
    core = ROOT / "core"
    model = ET.parse(core / "pom.xml")
    project = model.getroot()
    parent = project.find(NS + "parent")
    version = parent.findtext(NS + "version")
    group = parent.findtext(NS + "groupId")
    parent_id = parent.findtext(NS + "artifactId")
    artifacts = directory / "repo" / group.replace(".", "/")
    for name, folder in [(parent_id, ROOT), ("core", core)]:
        target = artifacts / name / version
        target.mkdir(parents=True)
        shutil.copyfile(folder / "pom.xml", target / f"{name}-{version}.pom")
    jar = f"core-{version}.jar"
    shutil.copyfile(core / "target" / jar, artifacts / "core" / version / jar)

    ET.SubElement(parent, NS + "relativePath")
    project.find(NS + "artifactId").text = "nullaway-consumer"
    project.remove(project.find(NS + "build"))
    project.remove(project.find(NS + "properties"))
    dependencies = project.find(NS + "dependencies")
    dependencies.clear()
    dependency = ET.SubElement(dependencies, NS + "dependency")
    for key, value in [("groupId", group), ("artifactId", "core"), ("version", version)]:
        ET.SubElement(dependency, NS + key).text = value
    model.write(directory / "pom.xml", encoding="utf-8")


def check(directory):
    subprocess.run([str(ROOT / "mvnw"), "-B", "-ntp", "-pl", "core", "-Pnullaway",
                    "clean", "verify"], cwd=ROOT, check=True)
    prepare(directory)
    source = directory / "src/main/java/Consumer.java"
    source.parent.mkdir(parents=True)
    command = [str(ROOT / "mvnw"), "-B", "-ntp", "-f", str(directory / "pom.xml"),
               f"-Dmaven.repo.local={directory / 'repo'}",
               f"-Dmaven.repo.local.tail={Path.home() / '.m2/repository'}",
               "-Pnullaway", "clean", "compile"]
    source.write_text(SOURCE % ("provider.peek().toLowerCase(Locale.ROOT);",
                                "snapshot.window().id();"), encoding="utf-8")
    result = subprocess.run(command, cwd=ROOT, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True)
    # verifies: CORE-01/C CORE-11/B
    if result.returncode == 0:
        raise SystemExit("NullAway accepted unsafe dereferences")
    for expression in ("provider.peek()", "snapshot.window()"):
        diagnostic = re.search(r"Consumer\.java.*\[NullAway\].*" + re.escape(expression) + ".*", result.stdout)
        if not diagnostic:
            raise SystemExit(result.stdout + f"\nExpected a NullAway diagnostic for {expression}")
        print(diagnostic.group(), flush=True)
    source.write_text(SOURCE % ("""String token = provider.peek();
            if (token != null) token.toLowerCase(Locale.ROOT);""",
                                """var window = snapshot.window();
        if (window != null) window.id();"""), encoding="utf-8")
    subprocess.run(command, cwd=ROOT, check=True)


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as work:
        check(Path(work))
