#!/usr/bin/env python3
"""Check packaged configuration and logging from independent directories."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile


MAIN = "de.neitzel.lib.nativecheck.configuration.ConfigurationApp"
TARGET = Path(__file__).resolve().parent / "target"
RESOURCE = "/log4j.default.properties"
RESOURCE_PATH = "/example/configuration/"


def log_config(path, source):
    path.write_text(
        "log4j.rootLogger=INFO, FILE\n"
        "log4j.appender.FILE=org.apache.log4j.FileAppender\n"
        f"log4j.appender.FILE.File={source}.log\n"
        "log4j.appender.FILE.ImmediateFlush=true\n"
        "log4j.appender.FILE.layout=org.apache.log4j.PatternLayout\n"
        f"log4j.appender.FILE.layout.ConversionPattern={source}:%m%n\n",
        encoding="utf-8",
    )


def stage_jvm(distribution):
    jars = []
    dependencies = TARGET / "dependency"
    local = {}
    for source in sorted(dependencies.rglob("*.jar")):
        relative = source.relative_to(dependencies)
        destination = distribution / relative
        destination.parent.mkdir(exist_ok=True, parents=True)
        jars.append(Path(shutil.copy2(source, destination)))
        if relative.parts[:3] == ("de", "neitzel", "lib"):
            artifact = relative.parts[3]
            assert artifact not in local, f"Multiple staged versions of {artifact}; rebuild with clean package"
            local[artifact] = destination.parent
    core = local["core"]
    log4j = local["log4j"]
    (core / "settings.properties").write_text("source=neighbor\n", encoding="utf-8")
    log_config(log4j / "logging.properties", "neighbor")
    jar = Path(shutil.copy2(TARGET / "configuration-app-1.jar", distribution))
    absent = distribution / "configuration-without-default.jar"
    with ZipFile(jar) as source, ZipFile(absent, "w") as filtered:
        for entry in source.infolist():
            if entry.filename != RESOURCE.lstrip("/"):
                filtered.writestr(entry, source.read(entry))
    return jars, jar, absent


def exercise(evidence, java, native, missing_native_default):
    distribution = evidence / "moved distribution with spaces"
    if native:
        shutil.copytree(TARGET / "app", distribution)
        base = [distribution / "configuration-app", "-XX:MissingRegistrationReportingMode=Exit"]
    else:
        distribution.mkdir()
        dependencies, jar, absent = stage_jvm(distribution)

    external = evidence / "external options"
    external.mkdir()
    config = external / "explicit.properties"
    config.write_text("source=explicit\n", encoding="utf-8")
    logging = external / "explicit logging.properties"
    log_config(logging, "explicit")
    override = external / "override.properties"
    log_config(override, "override")

    environment = {
        key: value for key, value in os.environ.items()
        if key not in {"JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH", "LD_LIBRARY_PATH"}
    }

    def run(case, args, setup=None, expected=(), appender=None, warning=None, system=(), no_default=False):
        working = evidence / case
        working.mkdir()
        if setup:
            setup(working)
        if native:
            command = [*base, *system, *args]
        else:
            classpath = os.pathsep.join(map(str, [absent if no_default else jar, *dependencies]))
            command = [java, *system, "-cp", classpath, MAIN, *args]
        result = subprocess.run(command, cwd=working, env=environment, timeout=30,
                                capture_output=True, text=True, encoding="utf-8")
        (working / "stdout.txt").write_text(result.stdout, encoding="utf-8")
        (working / "stderr.txt").write_text(result.stderr, encoding="utf-8")
        assert result.returncode == 0, (case, result.returncode, result.stdout, result.stderr)
        assert all(line in result.stdout.splitlines() for line in expected), (case, result.stdout)
        if appender:
            assert (working / f"{appender}.log").read_text(encoding="utf-8") == f"{appender}:configuration probe\n"
            assert sorted(path.name for path in working.glob("*.log")) == [f"{appender}.log"]
        if warning:
            assert warning in result.stderr, (case, result.stderr)
            assert not list(working.glob("*.log")), case
        print("PASS " + case, flush=True)

    if missing_native_default:
        with ZipFile(TARGET / "configuration-app-1.jar") as artifact:
            assert RESOURCE.lstrip("/") not in artifact.namelist(), "Consumer default is still packaged"
        run("log-missing-default", ["log-default"],
            warning="consumer fallback resource not found: /log4j.default.properties")
        return

    def working_config(directory):
        (directory / "settings.properties").write_text("source=working\n", encoding="utf-8")

    run("config-explicit", ["config", config], working_config, expected=["source=explicit"])
    run("config-working", ["config", "settings.properties"], working_config, expected=["source=working"])
    run("config-missing", ["config", "absent.properties"], expected=["source=initial"])
    run("log-explicit", ["log", logging, RESOURCE], lambda directory: log_config(directory / "logging.properties", "working"),
        appender="explicit")
    run("log-working", ["log", "logging.properties", RESOURCE],
        lambda directory: log_config(directory / "logging.properties", "working"), appender="working")
    run("log-consumer", ["log-default"], appender="resource")
    run("log-system-property", ["log", logging, RESOURCE], appender="override",
        system=[f"-Dlog4j.configuration={override.as_uri()}"])
    if native:
        (distribution / "settings.properties").write_text("source=executable-neighbor\n", encoding="utf-8")
        log_config(distribution / "log4j.properties", "executable-neighbor")
        run("config-executable-neighbor", ["config", "settings.properties"], expected=["source=executable-neighbor"])
        run("log-executable-neighbor", ["log-default"], appender="executable-neighbor")
    else:
        run("config-neighbor", ["config", "settings.properties"], expected=["source=neighbor"])
        run("log-neighbor", ["log", "logging.properties", RESOURCE], appender="neighbor")
        run("log-missing-default", ["log-default"], no_default=True,
            warning="consumer fallback resource not found: /log4j.default.properties")
    run("consumer-resources", ["resources", RESOURCE_PATH + "message.sql",
                              "example.configuration.Messages", RESOURCE_PATH + "note.txt"],
        expected=["sql=SELECT 42;", "bundle=Grüße", "note=consumer resource"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--java-home", type=Path)
    mode.add_argument("--native", action="store_true")
    mode.add_argument("--missing-native-default", action="store_true")
    args = parser.parse_args()
    evidence = Path(tempfile.mkdtemp(prefix="configuration-app-")).resolve()
    print("Evidence: " + str(evidence), flush=True)
    java = args.java_home.resolve() / "bin/java" if args.java_home else None
    exercise(evidence, java, args.native or args.missing_native_default, args.missing_native_default)


if __name__ == "__main__":
    main()
