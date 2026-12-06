#!/usr/bin/env python3
"""Qualify a packaged IMAPS consumer against a separate localhost test server."""

import argparse
from contextlib import contextmanager
from email import policy
from email.message import EmailMessage
import imaplib
import os
from pathlib import Path
import re
import shutil
import ssl
import subprocess
import tempfile
import time


FIXTURE = Path(__file__).resolve().parent
MAIN = "de.neitzel.lib.nativecheck.imap.ImapProbe"
STORE_PASSWORD = "fixture-store"
USER = "reader"
PASSWORD = "fixture-password"


def environment():
    env = os.environ.copy()
    for variable in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH"):
        env.pop(variable, None)
    return env


def make_stores(keytool, root):
    for name in ("server", "unrelated"):
        keystore = root / f"{name}.p12"
        certificate = root / f"{name}.pem"
        truststore = root / f"{name}-trust.p12"
        commands = (
            ("-genkeypair", "-keyalg", "RSA", "-keysize", "2048", "-validity", "2",
             "-dname", f"CN={name}", "-ext", "SAN=DNS:localhost,IP:127.0.0.1", "-keystore", str(keystore)),
            ("-exportcert", "-rfc", "-keystore", str(keystore), "-file", str(certificate)),
            ("-importcert", "-noprompt", "-keystore", str(truststore), "-file", str(certificate)),
        )
        for options in commands:
            subprocess.run(
                [keytool, *options, "-alias", name, "-storetype", "PKCS12",
                 "-storepass", STORE_PASSWORD],
                cwd=root, env=environment(), capture_output=True, timeout=30, check=True,
            )


@contextmanager
def process(command, cwd, log):
    with log.open("wb") as output:
        child = subprocess.Popen(
            command, cwd=cwd, env=environment(), stdin=subprocess.PIPE,
            stdout=output, stderr=subprocess.STDOUT,
        )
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
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        contents = log.read_text(errors="replace")
        match = re.search(pattern, contents, re.MULTILINE)
        if match:
            return match
        if child.poll() is not None:
            raise AssertionError(f"Child exited with {child.returncode} while expecting {pattern!r}\n{contents}")
        time.sleep(0.05)
    raise AssertionError(f"Child did not emit {pattern!r}\n{contents}")


def assert_exit(child, log):
    status = child.wait(timeout=25)
    contents = log.read_text(errors="replace")
    if status != 0:
        raise AssertionError(f"Child exited with {status}\n{contents}")
    return contents


def server_command(java, target, root):
    return [
        java,
        f"-Dgreenmail.tls.keystore.file={root / 'server.p12'}",
        f"-Dgreenmail.tls.keystore.password={STORE_PASSWORD}",
        "-cp", str(target / "server/greenmail.jar"),
        str(FIXTURE / "server/LocalMailServer.java"),
    ]


def new_message():
    message = EmailMessage(policy=policy.SMTP)
    message["From"] = "sender@example.test"
    message["To"] = "reader@example.test"
    message["Subject"] = "Native IMAPS message"
    message.set_content("Grüße aus dem IMAPS-Postfach", charset="utf-8")
    message.add_attachment(bytes.fromhex("00ff0d0a6e6174697665"),
                           maintype="application", subtype="octet-stream", filename="receipt.bin")
    return message.as_bytes()


@contextmanager
def mailbox(port, root):
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    context.load_verify_locations(cafile=root / "server.pem")
    with imaplib.IMAP4_SSL("127.0.0.1", port, ssl_context=context, timeout=5) as imap:
        imap.login(USER, PASSWORD)
        yield imap


def check_rejection(runtime, port, work, root, missing_metadata):
    log = work / "rejected.log"
    command = [*runtime, "reject", str(port), str(root / "unrelated-trust.p12")]
    with process(command, work, log) as rejected:
        if missing_metadata:
            status = rejected.wait(timeout=25)
            transcript = log.read_text(errors="replace")
            assert status == 172 and "MissingResourceRegistrationError" in transcript, transcript
            assert "META-INF/javamail.default.address.map" in transcript, transcript
            assert "CERTIFICATE_REJECTED" not in transcript, transcript
            print("Native Image: omitted metadata caused MissingResourceRegistrationError "
                  f"for META-INF/javamail.default.address.map (exit {status})")
        else:
            transcript = assert_exit(rejected, log)
            assert "CERTIFICATE_REJECTED" in transcript and "INBOX_READY" not in transcript, transcript


def check_mail_trace(transcript):
    for marker in (
        "IMAPS_PROVIDER=com.sun.mail.imap.IMAPSSLStore",
        "successfully loaded resource: /META-INF/javamail.default.address.map",
        "successfully loaded resource: /META-INF/javamail.default.providers",
        "successfully loaded mailcap file: /META-INF/mailcap.default",
        "class com.sun.mail.handlers.multipart_mixed",
        "class com.sun.mail.handlers.text_plain",
        "MIME_VERIFIED",
        "IMAPS_CLOSED",
    ):
        assert marker in transcript, f"Missing {marker!r} in mail trace\n{transcript}"
    mailcap = r"(?m)^MailcapCommandMap: successfully loaded mailcap file from URL: .*/META-INF/mailcap$"
    assert re.search(mailcap, transcript), transcript
    for command in (r"STORE 1 \+FLAGS \(\\Seen\)", "LOGOUT"):
        request = re.search(r"(?m)^(\w+) " + command + r"$", transcript)
        assert request and re.search(r"(?m)^" + request[1] + r" OK\b", transcript), transcript


def check_delivery(runtime, port, work, root):
    log = work / "accepted.log"
    command = [*runtime, "read", str(port), str(root / "server-trust.p12")]
    with process(command, work, log) as accepted:
        wait_for(accepted, log, r"^INBOX_READY$")
        with mailbox(port, root) as imap:
            status, response = imap.append("INBOX", None, None, new_message())
            assert status == "OK", response
        accepted.stdin.write(b"\n")
        accepted.stdin.flush()
        check_mail_trace(assert_exit(accepted, log))
    with mailbox(port, root) as imap:
        status, response = imap.select("INBOX", readonly=True)
        assert (status, response) == ("OK", [b"1"]), response
        status, flags = imap.fetch("1", "(FLAGS)")
        assert status == "OK" and b"\\Seen" in flags[0], flags


def check_runtime(name, runtime, java, target, root, missing_metadata=False):
    work = root / (name + " foreign working directory")
    work.mkdir()
    log = work / "server.log"
    with process(server_command(java, target, root), work, log) as server:
        port = int(wait_for(server, log, r"^IMAPS_PORT=(\d+)$").group(1))
        assert port > 0
        check_rejection(runtime, port, work, root, missing_metadata)
        if not missing_metadata:
            check_delivery(runtime, port, work, root)
            print(f"{name}: IMAPS provider, mail resources, TLS rejection, MIME and acknowledged logout verified")


def main():
    if not __debug__:
        raise SystemExit("Run this qualification with Python assertions enabled")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java")
    parser.add_argument("--jvm-only", action="store_true")
    parser.add_argument("--native-only", action="store_true")
    parser.add_argument("--missing-metadata", action="store_true")
    args = parser.parse_args()
    if args.jvm_only and args.native_only:
        parser.error("--jvm-only and --native-only are mutually exclusive")
    if args.missing_metadata and not args.native_only:
        parser.error("--missing-metadata requires --native-only")
    java = shutil.which(args.java)
    if java is None:
        parser.error(f"Java executable not found: {args.java}")
    keytool = str(Path(java).resolve().with_name("keytool"))

    target = FIXTURE / "target"
    dependencies = (target / "runtime-classpath").read_text().strip()
    assert not any("greenmail" in Path(path).name for path in dependencies.split(os.pathsep))
    classpath = os.pathsep.join((str(target / "imap-mail.jar"), dependencies))
    with tempfile.TemporaryDirectory(prefix="IMAPS fixture ") as scratch:
        root = Path(scratch)
        make_stores(keytool, root)
        if not args.native_only:
            check_runtime("JVM", (java, "-cp", classpath, MAIN), java, target, root)
        if not args.jvm_only:
            native_dir = root / "moved application"
            shutil.copytree(target / "app", native_dir)
            native = (str(native_dir / "imap-mail"), "-XX:MissingRegistrationReportingMode=Exit")
            check_runtime("Native Image", native, java, target, root, args.missing_metadata)


if __name__ == "__main__":
    main()
