"""Controlled JMAP and Stalwart wire endpoints on two loopback origins."""

import argparse
import base64
import gzip
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import ssl
import sys
import threading


CORE = "urn:ietf:params:jmap:core"
STALWART = "urn:stalwart:jmap"
ACCOUNT = "fixture-account"
BLOB = "fixture-blob"
OCTETS = "application/octet-stream"
AUTH = {"primary": "Bearer primary-fixture", "peer": "Bearer peer-fixture"}
DOWNLOAD = "/blob/fixture-account/fixture-blob/Dok%20%C3%B6%2F%3F.bin?type=application%2Foctet-stream"


class Fixture:
    def __init__(self, directory):
        self.directory = directory
        self.origins = {}
        self.lock = threading.Lock()
        self.blob = None

    def trace(self, *fields):
        with self.lock:
            with (self.directory / "requests.jsonl").open("a", encoding="utf-8") as output:
                output.write(json.dumps(fields) + "\n")

    def state(self):
        return json.loads((self.directory / "schema-state.json").read_text(encoding="utf-8"))

    def session(self, role):
        origin = self.origins[role]
        return {
            "username": "peer-user" if role == "peer" else "fixture-user",
            "state": "session-state",
            "apiUrl": origin + "/jmap",
            "uploadUrl": origin + "/upload/{accountId}",
            "downloadUrl": origin + "/blob/{accountId}/{blobId}/{name}?type={type}",
            "eventSourceUrl": origin + "/events",
            "capabilities": {CORE: {"maxCallsInRequest": 8, "maxSizeUpload": 1024}, STALWART: {}},
            "accounts": {
                ACCOUNT: {"name": "Fixture", "isPersonal": True, "isReadOnly": False,
                          "accountCapabilities": {STALWART: {}}}
            },
            "primaryAccounts": {STALWART: ACCOUNT},
        }


class FixtureServer(ThreadingHTTPServer):
    def __init__(self, fixture, role, tls_context):
        self.fixture = fixture
        self.role = role
        self.tls_context = tls_context
        super().__init__(("127.0.0.1", 0), Handler)

    def get_request(self):
        connection, address = super().get_request()
        connection.settimeout(8)
        if self.tls_context:
            connection = self.tls_context.wrap_socket(
                connection, server_side=True, do_handshake_on_connect=False
            )
        return connection, address


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, _format, *_args):
        """Suppress the standard request log. The fixture records selected wire evidence."""

    def send(self, status, body=b"", content_type="text/plain", **headers):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        for key, value in headers.items():
            self.send_header(key, value)
        self.end_headers()
        if body:
            self.wfile.write(body)

    def json_response(self, value, status=200, media="application/json"):
        self.send(status, json.dumps(value, ensure_ascii=False).encode(), media)

    def authorize(self):
        header = self.headers.get("Authorization")
        role = self.server.role
        if header == AUTH[role]:
            self.server.fixture.trace(role, self.command, self.path, "authorized")
            return True
        self.server.fixture.trace(role, self.command, self.path, "absent" if header is None else "wrong")
        self.send(401 if header is None else 400, b"fixture-only credential diagnostic")
        return False

    def do_GET(self):
        if not self.authorize():
            return
        fixture = self.server.fixture
        role = self.server.role
        path = self.path
        if path in ("/.well-known/jmap", "/redirect-loop"):
            self.send(307, Location=path if path == "/redirect-loop" else "/session")
        elif path == "/cross-session":
            self.send(302, Location=fixture.origins["peer"] + "/session")
        elif path == "/session":
            self.json_response(fixture.session(role))
        elif path == "/bad-session":
            self.json_response({"state": "missing-other-fields"})
        elif role == "primary" and path == "/api/account":
            if fixture.state()["mode"] == "denied":
                self.send(401, b"fixture-only credential diagnostic")
            else:
                self.json_response({"permissions": ["sysDomainGet", "sysSystemSettingsGet"],
                                    "edition": "community", "locale": "de"})
        elif role == "primary" and path.startswith("/api/schema"):
            self.send_schema(fixture, path)
        elif role == "primary" and path == DOWNLOAD and fixture.blob is not None:
            self.send(200, fixture.blob, OCTETS)
        else:
            self.send(404)

    def send_schema(self, fixture, path):
        state = fixture.state()
        compressed = gzip.compress(json.dumps(state["document"], sort_keys=True).encode(), mtime=0)
        digest = base64.urlsafe_b64encode(hashlib.sha256(compressed).digest()).decode().rstrip("=")
        location = "/api/schema/" + digest
        if path == "/api/schema":
            if state["mode"] == "redirect":
                location = fixture.origins["peer"] + location
            self.send(302, Location=location)
        elif path == location:
            body = gzip.compress(b"{}", mtime=0) if state["mode"] == "corrupt" else compressed
            self.send(200, body, "application/json", **{"Content-Encoding": "gzip"})
        else:
            self.send(404)

    def do_POST(self):
        size = int(self.headers.get("Content-Length", "0"))
        if not 0 < size <= 8192:
            self.send(413)
            return
        body = self.rfile.read(size)
        if not self.authorize():
            return
        if self.server.role != "primary":
            self.send(404)
        elif self.path == "/upload/" + ACCOUNT:
            if self.headers.get("Content-Type") != OCTETS or body != bytes.fromhex("00ff0d0a6a6d6170"):
                self.send(400, b"unexpected upload contract")
                return
            self.server.fixture.blob = body
            self.json_response({"accountId": ACCOUNT, "blobId": BLOB, "type": OCTETS, "size": len(body)}, 201)
        elif self.path == "/jmap":
            self.jmap(json.loads(body))
        else:
            self.send(404)

    def jmap(self, request):
        calls = request["methodCalls"]
        if calls[0][1].get("reject"):
            self.json_response({"type": "urn:ietf:params:jmap:error:limit", "limit": "maxCallsInRequest",
                                "detail": "fixture-only server diagnostic"}, 400, "application/problem+json")
            return
        responses = []
        for method, arguments, call_id in calls:
            if method == "Core/echo":
                response = arguments
            elif method in ("x:SystemSettings/get", "x:Domain/get") and self.valid_registry(request, arguments):
                response = self.registry(method, arguments)
            else:
                method, response = "error", {"type": "unknownMethod"}
            responses.append([method, response, call_id])
        self.json_response({"methodResponses": responses, "sessionState": "session-state"})

    @staticmethod
    def valid_registry(request, arguments):
        return set(request["using"]) == {CORE, STALWART} and arguments["accountId"] == ACCOUNT

    def registry(self, method, arguments):
        if method == "x:SystemSettings/get":
            if arguments["ids"] == ["singleton"] and arguments["properties"] == ["id", "defaultDomainId"]:
                return {"accountId": ACCOUNT, "list": [{"id": "singleton", "defaultDomainId": "domain-a"}]}
        if method == "x:Domain/get":
            document = self.server.fixture.state()["document"]
            properties = document["fields"]["domain"]["properties"]
            modern = "enable" in properties
            flag = "enable" if modern else "isEnabled"
            if arguments["ids"] == ["domain-a"] and arguments["properties"] == ["id", "name", flag]:
                self.server.fixture.trace("projection", flag)
                return {"accountId": ACCOUNT, "notFound": [],
                        "list": [{"id": "domain-a", "name": "modern" if modern else "legacy", flag: modern}]}
        return {"accountId": ACCOUNT, "list": [], "notFound": arguments["ids"]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--certificate", type=Path)
    parser.add_argument("--key", type=Path)
    args = parser.parse_args()
    fixture = Fixture(args.directory)
    context = None
    if args.certificate:
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(args.certificate, args.key)
    scheme, host = ("https", "localhost") if context else ("http", "127.0.0.1")
    with FixtureServer(fixture, "primary", context) as primary, FixtureServer(fixture, "peer", context) as peer:
        servers = {"primary": primary, "peer": peer}
        threads = []
        for role, server in servers.items():
            fixture.origins[role] = f"{scheme}://{host}:{server.server_port}"
            thread = threading.Thread(target=server.serve_forever)
            thread.start()
            threads.append(thread)
        try:
            print("ORIGINS=" + json.dumps(fixture.origins), flush=True)
            sys.stdin.read()
        finally:
            for server in servers.values():
                server.shutdown()
            for thread in threads:
                thread.join()


if __name__ == "__main__":
    main()
