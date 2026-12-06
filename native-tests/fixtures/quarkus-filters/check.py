#!/usr/bin/env python3
"""Verify the filters from a separately packaged Quarkus consumer over loopback HTTP."""

import argparse
import contextlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import os
from pathlib import Path
import queue
import re
import shutil
import subprocess
import tempfile
import threading
import time
import urllib.parse
import urllib.request
import uuid
import zipfile


FIXTURE = Path(__file__).resolve().parent
INCOMING = "de.neitzel.quarkus.util.IncomingRequestFilter"
OUTGOING = "de.neitzel.quarkus.util.LoggingRequestFilter"
ROUTE = "de.neitzel.quarkus.util.GlobalRouteLogging"
LISTENING = re.compile(r"io\.quarkus\|.*Listening on: http://127\.0\.0\.1:(\d+)")
REGISTRATION_ERROR = re.compile(r"Missing\w+RegistrationError:")
HEADER = re.compile(r"Header ([^:]+)(?::.*)?")
REQUEST = re.compile(r"\bGET (\S+)$")
INBOUND_HEADER_VALUES = {
    "Authorization": "Bearer inbound-auth-fixture",
    "Cookie": "fixture=inbound-cookie-fixture",
    "X-Private": "inbound-private-fixture",
}
OUTBOUND_HEADER_VALUES = {
    "Authorization": "Bearer outbound-auth-fixture",
    "Cookie": "fixture=outbound-cookie-fixture",
}


def require(condition, message):
    if not condition:
        raise AssertionError(message)


@contextlib.contextmanager
def peer():
    received = queue.Queue()

    class PeerRequest(BaseHTTPRequestHandler):
        def do_GET(self):
            target = urllib.parse.urlsplit(self.path)
            marker = self.headers.get("X-Probe")
            if target.path not in ("/filtered", "/plain") or marker is None:
                self.send_error(400)
                return
            case = target.path.removeprefix("/")
            headers = {**OUTBOUND_HEADER_VALUES, f"X-{case.title()}-Probe": "outbound-private-fixture"}
            if target.query != f"probe=outbound-query-{marker}" or any(
                    self.headers.get(key) != value for key, value in headers.items()):
                self.send_error(400)
                return
            received.put((target.path, marker))
            body = f"peer:{marker}".encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, format, *args):
            pass

    with ThreadingHTTPServer(("127.0.0.1", 0), PeerRequest) as server:
        thread = threading.Thread(target=server.serve_forever)
        thread.start()
        try:
            yield f"http://127.0.0.1:{server.server_port}", received
        finally:
            server.shutdown()
            thread.join()


def await_port(process, transcript, native):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        log = transcript.read_text(encoding="utf-8")
        require(not REGISTRATION_ERROR.search(log), "Missing registration during Quarkus startup")
        if match := LISTENING.search(log):
            runtime = " native (powered by Quarkus " if native else " on JVM (powered by Quarkus "
            require(runtime in match.group(), f"Unexpected Quarkus runtime: {match.group()}")
            return int(match.group(1))
        require(process.poll() is None, f"Quarkus exited early ({process.returncode})")
        time.sleep(0.05)
    raise TimeoutError("Quarkus did not announce a loopback port")


def request(port, path, marker):
    url = f"http://127.0.0.1:{port}/fixture/{path}?probe=inbound-query-{marker}"
    headers = {**INBOUND_HEADER_VALUES, "X-Probe": marker, f"X-{path.title()}-Probe": marker}
    probe = urllib.request.Request(url, headers=headers)
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    with opener.open(probe, timeout=10) as response:
        require(response.status == 200, f"{url} returned {response.status}")
        return response.read().decode("utf-8")


def check_logs(transcript, markers, unindexed):
    log = transcript.read_text(encoding="utf-8")
    require(not REGISTRATION_ERROR.search(log), "Missing registration during HTTP requests")
    sensitive_values = (
        "inbound-auth-fixture", "inbound-cookie-fixture", "inbound-private-fixture",
        "outbound-auth-fixture", "outbound-cookie-fixture", "outbound-private-fixture",
        *markers.values(),
    )
    require(not any(value in log for value in sensitive_values),
            "A filter logged a fixture header value or query parameter")
    headers = set()
    targets = set()
    paths = set()
    for line in log.splitlines():
        logger, _, message = line.partition("|")
        if match := HEADER.fullmatch(message):
            headers.add((logger, match.group(1).lower()))
        if match := REQUEST.search(message):
            target = match.group(1)
            targets.add((logger, target))
            paths.add((logger, urllib.parse.urlsplit(target).path))

    require((OUTGOING, "x-filtered-probe") in headers and (OUTGOING, "/filtered") in targets,
            "The explicitly registered REST Client filter did not log its path and header name")
    require((OUTGOING, "x-plain-probe") not in headers and (OUTGOING, "/plain") not in paths,
            "The unregistered REST Client used the filter")
    require((INCOMING, "x-route-probe") not in headers and (INCOMING, "/fixture/route") not in paths,
            "A standalone Vert.x route unexpectedly used the REST request filter")
    if unindexed:
        require((INCOMING, "x-inbound-probe") not in headers and (INCOMING, "/fixture/inbound") not in paths,
                "The unindexed library unexpectedly supplied the REST request filter")
        require((ROUTE, "x-route-probe") not in headers and (ROUTE, "/fixture/route") not in paths,
                "The unindexed library unexpectedly supplied the Vert.x route filter")
    else:
        require((INCOMING, "x-inbound-probe") in headers and (INCOMING, "/fixture/inbound") in targets,
                "Missing discovered REST request filter path or header name")
        require((ROUTE, "x-route-probe") in headers and (ROUTE, "/fixture/route") in targets,
                "Missing discovered Vert.x route filter path or header name")


def run(command, work, unindexed, native):
    transcript = work / "quarkus.log"
    markers = {path: f"{path}-{uuid.uuid4().hex}" for path in ("inbound", "route", "filtered", "plain")}
    env = os.environ.copy()
    for key in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH"):
        env.pop(key, None)
    env["QUARKUS_HTTP_HOST"] = "127.0.0.1"
    env["QUARKUS_HTTP_PORT"] = "0"
    env["QUARKUS_PROFILE"] = "prod"
    with peer() as (upstream, received), transcript.open("wb") as stream:
        env["QUARKUS_REST_CLIENT_FILTERED_URL"] = upstream
        env["QUARKUS_REST_CLIENT_PLAIN_URL"] = upstream
        process = subprocess.Popen(command, cwd=work, env=env, stdout=stream, stderr=subprocess.STDOUT)
        try:
            port = await_port(process, transcript, native)
            for path, marker in markers.items():
                expected = f"peer:{marker}" if path in ("filtered", "plain") else marker
                require(request(port, path, marker) == expected, f"Unexpected response for {path}")
            require([received.get(timeout=2), received.get(timeout=2)] == [
                ("/filtered", markers["filtered"]), ("/plain", markers["plain"])
            ] and received.empty(), "The HTTP peer did not receive exactly the expected requests")
            check_logs(transcript, markers, unindexed)
        except Exception:
            print(transcript.read_text(encoding="utf-8"), end="")
            raise
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java")
    parser.add_argument("--native", action="store_true", help="Run the packaged Quarkus ELF")
    parser.add_argument("--unindexed", action="store_true", help="Expect missing automatic discovery")
    args = parser.parse_args()
    if args.native and args.unindexed:
        parser.error("Use --unindexed with the JVM package")

    output = FIXTURE / "target/app"
    with tempfile.TemporaryDirectory(prefix="Quarkus filters ") as temporary:
        work = Path(temporary)
        if args.native:
            runner = work / "quarkus-filters-runner"
            shutil.copy2(output / runner.name, runner)
            with runner.open("rb") as binary:
                require(binary.read(4) == b"\x7fELF", "The Quarkus runner is not an ELF binary")
            command = [str(runner), "-XX:MissingRegistrationReportingMode=Exit"]
        else:
            package = work / "quarkus-app"
            shutil.copytree(output, package)
            library, = (package / "lib/main").glob("de.neitzel.lib.quarkus-*.jar")
            with zipfile.ZipFile(library) as archive:
                indexed = "META-INF/jandex.idx" in archive.namelist()
            command = [args.java, "-jar", str(package / "quarkus-run.jar")]
        run(command, work, args.unindexed, args.native)
        if not args.native:
            require(indexed != args.unindexed, f"Unexpected Jandex index in packaged dependency: {library}")

    if args.unindexed:
        print("Unindexed JAR: outbound registration works, automatic REST and route discovery absent")
    elif args.native:
        print("Quarkus native (exact scope de.neitzel): REST, registered REST Client and Vert.x filters verified")
    else:
        print("JVM package: REST, registered REST Client and Vert.x filters verified")


if __name__ == "__main__":
    main()
