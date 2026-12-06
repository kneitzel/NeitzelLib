#!/usr/bin/env python3
"""Compare separate JVM and Native Image JMAP consumers at local HTTP(S) origins."""

import argparse
from contextlib import contextmanager
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time


FIXTURE = Path(__file__).resolve().parent
MAIN = "de.neitzel.lib.nativecheck.jmap.HttpProbe"
STORE_PASSWORD = "fixture-store"


def environment():
    env = os.environ.copy()
    for name in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH"):
        env.pop(name, None)
    return env


def make_stores(keytool, root):
    for name in ("server", "unrelated"):
        certificate = root / f"{name}.pem"
        subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2",
                        "-subj", f"/CN={name}", "-addext", "subjectAltName=DNS:localhost",
                        "-keyout", str(root / f"{name}.key"), "-out", str(certificate)],
                       cwd=root, env=environment(), capture_output=True, timeout=30, check=True)
        subprocess.run([keytool, "-importcert", "-noprompt", "-alias", name, "-storetype", "PKCS12",
                        "-storepass", STORE_PASSWORD, "-file", str(certificate),
                        "-keystore", str(root / f"{name}.p12")],
                       cwd=root, env=environment(), capture_output=True, timeout=30, check=True)


@contextmanager
def process(command, cwd, log):
    with log.open("wb") as stream:
        child = subprocess.Popen(command, cwd=cwd, env=environment(), stdin=subprocess.PIPE,
                                 stdout=stream, stderr=subprocess.STDOUT)
        try:
            yield child
        finally:
            if child.poll() is None:
                child.stdin.close()
                try:
                    child.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    child.kill()
                    child.wait(timeout=5)


def wait_for(child, log, pattern):
    deadline = time.monotonic() + 20
    while time.monotonic() < deadline:
        contents = log.read_text(errors="replace")
        found = re.search(pattern, contents, re.MULTILINE)
        if found:
            return found
        if child.poll() is not None:
            raise AssertionError(f"Child exited with {child.returncode} while expecting {pattern!r}\n{contents}")
        time.sleep(0.05)
    raise AssertionError(f"Child did not emit {pattern!r}\n{contents}")


def assert_exit(child, log, status=0):
    actual = child.wait(timeout=25)
    transcript = log.read_text(errors="replace")
    if actual != status:
        raise AssertionError(f"Expected child exit {status}, received {actual}\n{transcript}")
    return transcript


def schema_state(work, mode, flag):
    document = {
        "fields": {"domain": {"properties": {"name": {}, flag: {}}}},
        "schemas": {"x:Domain": {"schemaName": "domain"}},
    }
    staging = work / "schema-next.json"
    staging.write_text(json.dumps({"mode": mode, "document": document}), encoding="utf-8")
    staging.replace(work / "schema-state.json")


def verify_wire(trace):
    events = [json.loads(line) for line in trace.read_text().splitlines()]
    peer_requests = [record for record in events if record[0] == "peer"]
    assert peer_requests == [
        ["peer", "GET", "/session", "absent"], ["peer", "GET", "/session", "authorized"]
    ], peer_requests
    assert [record for record in events if record[0] == "projection"] == [
        ["projection", "enable"], ["projection", "isEnabled"]
    ], events
    paths = [record[2] for record in events if record[0] == "primary"]
    assert paths.count("/api/schema") == 5, paths
    versions = [path for path in paths if path.startswith("/api/schema/")]
    assert len(versions) == len(set(versions)) == 3, paths
    assert paths.count("/redirect-loop") == 6, paths


def check_tls_failures(runtime, endpoints, work, root):
    cases = (
        ("reject", endpoints, "unrelated.p12", "TLS_REJECTED"),
        ("reject-identity", [url.replace("localhost", "127.0.0.1") for url in endpoints],
         "server.p12", "TLS_IDENTITY_REJECTED"),
    )
    for action, origins, truststore, marker in cases:
        log = work / f"{action}.log"
        with process([*runtime, action, *origins, str(root / truststore)], work, log) as rejected:
            assert marker in assert_exit(rejected, log), log.read_text()


def check_runtime(name, runtime, scheme, root, missing_resolver=False):
    work = root / f"{name} {scheme} foreign working directory"
    work.mkdir()
    schema_state(work, "normal", "enable")
    server_cmd = [sys.executable, str(FIXTURE / "server.py"), str(work)]
    trust = "-"
    if scheme == "https":
        server_cmd += ["--certificate", str(root / "server.pem"), "--key", str(root / "server.key")]
        trust = str(root / "server.p12")
    server_log = work / "server.log"
    trace = work / "requests.jsonl"
    with process(server_cmd, work, server_log) as server:
        origins = json.loads(wait_for(server, server_log, r"^ORIGINS=(.*)$")[1])
        endpoints = [origins["primary"], origins["peer"]]
        if missing_resolver:
            log = work / "missing-resolver.log"
            with process([*runtime, "reject", *endpoints, str(root / "unrelated.p12")], work, log) as rejected:
                transcript = assert_exit(rejected, log, 172)
                assert "MissingResourceRegistrationError" in transcript, transcript
                assert "META-INF/services/java.net.spi.InetAddressResolverProvider" in transcript, transcript
                assert "TLS_REJECTED" not in transcript and not trace.exists(), transcript
            print("Native Image HTTPS: omitted net metadata caused MissingResourceRegistrationError "
                  "for InetAddressResolverProvider (exit 172)")
            return
        if scheme == "https":
            check_tls_failures(runtime, endpoints, work, root)
            assert not trace.exists(), "A rejected HTTPS request reached the HTTP handler"
        log = work / "consumer.log"
        with process([*runtime, "check", *endpoints, trust], work, log) as consumer:
            for marker, mode, flag in (
                ("SCHEMA_ONE_CHECKED", "normal", "isEnabled"),
                ("SCHEMA_TWO_CHECKED", "corrupt", "unexpected"),
                ("BAD_DIGEST_CHECKED", "redirect", "isEnabled"),
                ("BAD_REDIRECT_CHECKED", "denied", "isEnabled"),
            ):
                wait_for(consumer, log, f"^{marker}$")
                schema_state(work, mode, flag)
                consumer.stdin.write(b"\n")
                consumer.stdin.flush()
            assert "HTTP_CONTRACT_OK" in assert_exit(consumer, log), log.read_text()
        verify_wire(trace)
    print(f"{name} {scheme.upper()}: JMAP, blob and runtime Stalwart schema contracts verified")


def main():
    if not __debug__:
        raise SystemExit("Run this qualification with Python assertions enabled")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java")
    runtime = parser.add_mutually_exclusive_group()
    runtime.add_argument("--jvm-only", action="store_true")
    runtime.add_argument("--native-only", action="store_true")
    parser.add_argument("--scheme", choices=("both", "http", "https"), default="both")
    parser.add_argument("--missing-resolver", action="store_true")
    args = parser.parse_args()
    if args.missing_resolver and (not args.native_only or args.scheme != "https"):
        parser.error("--missing-resolver requires --native-only --scheme https")
    java = shutil.which(args.java)
    if java is None:
        parser.error(f"Java executable not found: {args.java}")
    schemes = ("http", "https") if args.scheme == "both" else (args.scheme,)
    target = FIXTURE / "target"
    dependencies = (target / "runtime-classpath").read_text().strip()
    classpath = os.pathsep.join((str(target / "jmap-http.jar"), dependencies))
    with tempfile.TemporaryDirectory(prefix="JMAP HTTP fixture ") as scratch:
        root = Path(scratch)
        if "https" in schemes:
            make_stores(str(Path(java).resolve().with_name("keytool")), root)
        if not args.jvm_only:
            native_dir = root / "moved application"
            shutil.copytree(target / "app", native_dir)
            native = (str(native_dir / "jmap-http"), "-XX:MissingRegistrationReportingMode=Exit")
        for scheme in schemes:
            if not args.native_only:
                check_runtime("JVM", (java, "-cp", classpath, MAIN), scheme, root)
            if not args.jvm_only:
                check_runtime("Native Image", native, scheme, root, args.missing_resolver)


if __name__ == "__main__":
    main()
