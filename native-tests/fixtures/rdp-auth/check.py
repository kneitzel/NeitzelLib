#!/usr/bin/env python3
"""Compare packaged RDP authentication on a JDK and in strict Native Image."""

import argparse
import concurrent.futures
import contextlib
import os
import shutil
import socket
import subprocess
import tempfile
import time
from pathlib import Path

import peer


FIXTURE = Path(__file__).resolve().parent
TLS = FIXTURE.parents[2] / "rdp/src/test/resources/tls"
MAIN = "de.neitzel.lib.nativecheck.rdp.AuthenticationProbe"
REALM = "NATIVE.TEST"


def listen():
    listener = socket.socket(socket.AF_INET)
    listener.bind(("127.0.0.1", 0))
    listener.listen(1)
    return listener


def clean_environment():
    env = os.environ.copy()
    for name in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "KRB5CCNAME", "KRB5_CONFIG",
                 "KRB5_KTNAME", "KRB5_KDC_PROFILE", "KRB5RCACHEDIR"):
        env.pop(name, None)
    return env


def run_tool(command, directory, env):
    subprocess.run(command, cwd=directory, env=env, check=True, stdout=subprocess.PIPE,
                   stderr=subprocess.STDOUT, text=True, timeout=15)


def provision_realm(directory, port):
    config = directory / "krb5.conf"
    profile = directory / "kdc.conf"
    keytab = directory / "fixture.keytab"
    config.write_text(f"""[libdefaults]
    default_realm = {REALM}
    dns_lookup_kdc = false
    dns_lookup_realm = false
    rdns = false
[realms]
    {REALM} = {{
        kdc = 127.0.0.1:{port}
    }}
[domain_realm]
    localhost = {REALM}
""")
    profile.write_text(f"""[kdcdefaults]
    kdc_listen = 127.0.0.1:{port}
    kdc_tcp_listen = 127.0.0.1:{port}
[realms]
    {REALM} = {{
        database_name = {directory / "principal"}
        key_stash_file = {directory / "stash"}
    }}
[logging]
    kdc = FILE:{directory / "kdc-exchange.log"}
""")
    env = clean_environment() | {
        "KRB5_CONFIG": str(config), "KRB5_KDC_PROFILE": str(profile),
        "KRB5CCNAME": f"FILE:{directory / 'no-ticket-cache'}", "KRB5RCACHEDIR": str(directory),
    }
    run_tool(["kdb5_util", "-r", REALM, "-P", "fixture-only-master", "create", "-s"], directory, env)
    for operation in ("addprinc +requires_preauth -pw Password fixture", "addprinc -randkey TERMSRV/localhost",
                      f"ktadd -k {keytab.name} TERMSRV/localhost"):
        run_tool(["kadmin.local", "-r", REALM, "-q", operation], directory, env)
    return config, keytab, env


@contextlib.contextmanager
def realm(directory):
    with (directory / "kdc.log").open("w+") as log, listen() as reserved, \
            socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as reserved_udp:
        port = reserved.getsockname()[1]
        reserved_udp.bind(("127.0.0.1", port))
        config, keytab, env = provision_realm(directory, port)
        reserved_udp.close()
        reserved.close()  # MIT krb5 1.21 binds the configured port itself.
        process = subprocess.Popen(
            ["krb5kdc", "-n", "-r", REALM, "-P", str(directory / "kdc.pid")],
            cwd=directory, env=env, stdout=log, stderr=subprocess.STDOUT
        )
        try:
            deadline = time.monotonic() + 5
            while time.monotonic() < deadline:
                if process.poll() is not None:
                    log.seek(0)
                    raise RuntimeError(f"Local KDC failed: {log.read()}")
                if not (directory / "kdc.pid").is_file():
                    time.sleep(0.05)
                    continue
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=0.1):
                        break
                except OSError:
                    time.sleep(0.05)
            else:
                raise TimeoutError("Local KDC never opened its loopback port")
            yield config, keytab, env
        finally:
            process.terminate()
            try:
                process.wait(timeout=5)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


def probe(runtime, scenario, work, trust_store, config, keytab, env):
    tls = [f"-Djavax.net.ssl.trustStore={trust_store}", "-Djavax.net.ssl.trustStorePassword=fixture-only"]
    kerberos = [f"-Djava.security.krb5.conf={config}"] if scenario.startswith("kerberos") else []
    prefix, suffix = runtime
    with listen() as listener, concurrent.futures.ThreadPoolExecutor(max_workers=1) as runners:
        result = runners.submit(peer.run, listener, scenario, TLS, keytab)
        command = [*prefix, *tls, *kerberos, *suffix, scenario, str(listener.getsockname()[1])]
        completed = subprocess.run(command, cwd=work, env=env, timeout=25,
                                   capture_output=True, text=True)
        if completed.returncode != 0:
            try:
                result.result(timeout=23)
            except Exception as failure:
                print(f"Fixture peer: {failure}")
            raise AssertionError(f"Expected success, got {completed.returncode}:\n"
                                 f"{completed.stdout}{completed.stderr}")
        status = result.result(timeout=23)
        assert f"PASS {scenario} " in completed.stdout, completed
        print(completed.stdout.strip())
        print(f"  Peer: {status}")


def main():
    if not __debug__:
        raise SystemExit("Run this qualification with Python assertions enabled")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java")
    parser.add_argument("--jvm-only", action="store_true")
    parser.add_argument("--no-kerberos", action="store_true", help="Run the independent TLS and NTLMv2 cases only")
    args = parser.parse_args()
    java = shutil.which(args.java)
    if java is None:
        parser.error(f"Cannot find Java executable: {args.java}")
    target = FIXTURE / "target"
    dependencies = (target / "runtime-classpath").read_text().strip()
    jvm = ([java], ["-cp", os.pathsep.join((str(target / "rdp-auth.jar"), dependencies)), MAIN])
    with tempfile.TemporaryDirectory(prefix="RDP auth ") as path:
        root = Path(path)
        work = root / "foreign working directory"
        work.mkdir()
        distributions = {"JVM": jvm}
        if not args.jvm_only:
            moved = root / "relocated native app"
            shutil.copytree(target / "app", moved)
            distributions["Native Image"] = ([str(moved / "rdp-auth"), "-XX:MissingRegistrationReportingMode=Exit"], [])
        trust_store = root / "loopback.p12"
        other_store = root / "unrelated.p12"
        env = clean_environment()
        keytool = str(Path(java).resolve().with_name("keytool"))
        run_tool([keytool, "-importcert", "-noprompt", "-alias", "loopback", "-file", str(TLS / "ca.pem"),
                  "-keystore", str(trust_store), "-storepass", "fixture-only"], root, env)
        run_tool([keytool, "-genkeypair", "-keyalg", "EC", "-dname", "CN=Unrelated Fixture CA",
                  "-validity", "1", "-alias", "unrelated", "-keystore", str(other_store),
                  "-storepass", "fixture-only"], root, env)
        for label, runtime in distributions.items():
            print(f"{label} public RDP session")
            for scenario in ("untrusted", "wrong-name", "fingerprint", "ntlm-hybrid", "ntlm-hybrid-ex", "ntlm-denied"):
                selected_store = other_store if scenario in {"untrusted", "fingerprint"} else trust_store
                probe(runtime, scenario, work, selected_store, None, None, env)
        if args.no_kerberos:
            return

        with realm(root) as (config, keytab, kerberos_env):
            # Python GSSAPI in the test peer reads the same isolated realm and replay cache.
            os.environ.update({name: kerberos_env[name] for name in ("KRB5_CONFIG", "KRB5RCACHEDIR")})
            transcript = root / "kdc-exchange.log"
            for label, runtime in distributions.items():
                print(f"{label} local Kerberos CredSSP")
                initial = transcript.stat().st_size
                for scenario in ("kerberos-bad-password", "kerberos"):
                    probe(runtime, scenario, work, trust_store, config, keytab, kerberos_env)
                exchange = transcript.read_bytes()[initial:].decode(errors="replace").splitlines()
                for request, outcome, principal in (
                    ("AS_REQ", "PREAUTH_FAILED", "fixture@NATIVE.TEST"),
                    ("AS_REQ", "ISSUE", "krbtgt/NATIVE.TEST@NATIVE.TEST"),
                    ("TGS_REQ", "ISSUE", "TERMSRV/localhost@NATIVE.TEST"),
                ):
                    assert any(request in line and outcome in line and principal in line for line in exchange), (
                        f"Missing KDC evidence {request} {outcome} {principal} on {label}: {exchange}"
                    )
                print(f"  KDC: password rejection, TGT and TERMSRV service ticket verified on {label}")



if __name__ == "__main__":
    main()
