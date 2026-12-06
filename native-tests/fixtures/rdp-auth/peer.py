"""Loopback test peer for the RDP TLS and CredSSP exchange only."""

import hashlib
import hmac
import socket
import ssl
import struct
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.decrepit.ciphers.algorithms import ARC4
from cryptography.hazmat.primitives.ciphers import Cipher
from cryptography.hazmat.primitives.serialization import Encoding, PublicFormat


REQUEST = bytes.fromhex("030000130ee00000000000010008000b000000")
CONFIRM = bytes.fromhex("030000130ed0000000000002000800")
VERSION = bytes.fromhex("a003020106")
NTLM = b"NTLMSSP\0"
# MS-NLMP's example for the fixture-only User/Domain/Password tuple.
RESPONSE_KEY = bytes.fromhex("0c868a403bfd7a93a3001ef22ef02e3f")
CHALLENGE = bytes.fromhex("0123456789abcdef")


def der(tag, data):
    if len(data) < 128:
        size = bytes([len(data)])
    else:
        count = (len(data).bit_length() + 7) // 8
        size = bytes([128 | count]) + len(data).to_bytes(count, "big")
    return bytes([tag]) + size + data


def take_field(data, tag):
    assert len(data) >= 2 and data[0] == tag, f"Expected DER tag {tag:#x}"
    size = data[1]
    start = 2
    if size & 128:
        count = size & 127
        assert 1 <= count <= 2 and len(data) >= 2 + count
        start += count
        size = int.from_bytes(data[2:start], "big")
    end = start + size
    assert end <= len(data), "Truncated DER field"
    return data[start:end], data[end:]


def field(data, tag):
    value, rest = take_field(data, tag)
    assert not rest, f"Trailing DER at tag {tag:#x}"
    return value


def receive(stream):
    header = stream.read(2)
    assert len(header) == 2 and header[0] == 0x30, f"Expected TSRequest, received {header.hex()}"
    size = header[1]
    if size & 128:
        count = size & 127
        assert 1 <= count <= 2
        size = int.from_bytes(stream.read(count), "big")
    body = stream.read(size)
    assert len(body) == size and body.startswith(VERSION), "Invalid CredSSP v6 packet"
    return body[len(VERSION):]


def octets(index, data):
    return der(0xA0 + index, der(4, data))


def token(data):
    return der(0xA1, der(0x30, der(0x30, octets(0, data))))


def negotiation_token(wrapper):
    tokens = field(wrapper, 0x30)
    entry = field(tokens, 0x30)
    return field(field(entry, 0xA0), 4)


def read_token(data):
    return negotiation_token(field(data, 0xA1))


def send(sock, *parts):
    sock.sendall(der(0x30, VERSION + b"".join(parts)))


def hmac_md5(key, *parts):
    return hmac.digest(key, b"".join(parts), "md5")


def rc4(key):
    return Cipher(ARC4(key), mode=None).encryptor()


class Protection:
    """Independent NTLM session signature and sealing state for one direction."""

    def __init__(self, key, direction):
        def derive(purpose):
            return hashlib.md5(key + b"session key to " + direction + b" " + purpose + b" key magic constant\0").digest()

        self.signing_key = derive(b"signing")
        self.cipher = rc4(derive(b"sealing"))
        self.sequence = 0

    def signature(self, content):
        sequence = struct.pack("<I", self.sequence)
        self.sequence += 1
        checksum = self.cipher.update(hmac_md5(self.signing_key, sequence, content)[:8])
        return b"\x01\0\0\0" + checksum + sequence

    def wrap(self, content):
        ciphertext = self.cipher.update(content)
        return self.signature(content) + ciphertext

    def unwrap(self, wrapped):
        assert len(wrapped) > 16, "Missing signed payload"
        plaintext = self.cipher.update(wrapped[16:])
        assert hmac.compare_digest(wrapped[:16], self.signature(plaintext)), "Invalid NTLM session signature"
        return plaintext


def ntlm_context(sock, stream):
    negotiate = read_token(receive(stream))
    assert negotiate[:12] == NTLM + struct.pack("<I", 1), "Expected NTLM negotiate"
    # NetBIOS computer and domain name, fixed timestamp and terminating AV pair.
    names = [(1, "LOCALHOST".encode("utf-16le")), (2, "Domain".encode("utf-16le")),
             (7, struct.pack("<Q", 132447552000000000)), (0, b"")]
    pairs = b"".join(struct.pack("<HH", kind, len(value)) + value for kind, value in names)
    flags = 0x62080231
    challenge = (NTLM + struct.pack("<III", 2, 0, 0) + struct.pack("<I", flags) + CHALLENGE
                 + bytes(8) + struct.pack("<HHI", len(pairs), len(pairs), 56) + bytes.fromhex("000000000000000f")
                 + pairs)
    send(sock, token(challenge))
    reply = receive(stream)
    mechanism, remaining = take_field(reply, 0xA1)
    authenticate = negotiation_token(mechanism)
    assert authenticate[:12] == NTLM + struct.pack("<I", 3), "Expected NTLM authenticate"

    def payload(index):
        size, capacity, offset = struct.unpack_from("<HHI", authenticate, 12 + index * 8)
        assert size == capacity and 88 <= offset <= len(authenticate) - size
        return authenticate[offset:offset + size]

    assert payload(2).decode("utf-16le") == "Domain" and payload(3).decode("utf-16le") == "User"
    proof, blob = payload(1)[:16], payload(1)[16:]
    assert hmac.compare_digest(proof, hmac_md5(RESPONSE_KEY, CHALLENGE, blob)), "Invalid NTLMv2 proof"
    key = rc4(hmac_md5(RESPONSE_KEY, proof)).update(payload(5))
    assert len(key) == 16, "Wrong exported session key length"
    mic = authenticate[72:88]
    zeroed = authenticate[:72] + bytes(16) + authenticate[88:]
    assert hmac.compare_digest(mic, hmac_md5(key, negotiate, challenge, zeroed)), "Invalid transcript MIC"
    return remaining, Protection(key, b"client-to-server").unwrap, Protection(key, b"server-to-client").wrap


def kerberos_context(sock, stream, keytab):
    import gssapi

    credentials = gssapi.Credentials(usage="accept", store={"keytab": str(keytab)})
    context = gssapi.SecurityContext(creds=credentials, usage="accept")
    for _ in range(4):
        reply = context.step(read_token(receive(stream)))
        if reply:
            send(sock, token(reply))
        if context.complete:
            break
    assert context.complete and str(context.initiator_name) == "fixture@NATIVE.TEST"

    def unwrap(data):
        result = context.unwrap(data)
        assert result.encrypted
        return result.message

    def wrap(data):
        result = context.wrap(data, encrypt=True)
        assert result.encrypted
        return result.message

    return receive(stream), unwrap, wrap


def check_delegation(sock, stream, scenario, keytab, peer_key):
    kerberos = scenario == "kerberos"
    remaining, unwrap, wrap = (kerberos_context(sock, stream, keytab) if kerberos else ntlm_context(sock, stream))
    proof_field, nonce_field = take_field(remaining, 0xA3)
    proof = field(proof_field, 4)
    nonce = field(field(nonce_field, 0xA5), 4)
    assert len(nonce) == 32, "Wrong TLS binding nonce size"

    def binding(direction):
        return hashlib.sha256(b"CredSSP " + direction + b" Binding Hash\0" + nonce + peer_key).digest()

    assert hmac.compare_digest(unwrap(proof), binding(b"Client-To-Server")), "Invalid certificate binding"
    send(sock, octets(3, wrap(binding(b"Server-To-Client"))))
    protected = field(field(receive(stream), 0xA2), 4)
    user = "fixture@NATIVE.TEST" if kerberos else "User"
    password_fields = b"".join(octets(index, value.encode("utf-16le"))
                               for index, value in enumerate(("Domain", user, "Password")))
    expected = der(0x30, bytes.fromhex("a003020101") + octets(1, der(0x30, password_fields)))
    assert hmac.compare_digest(unwrap(protected), expected), "Incorrect fixture credential delegation"


def run(listener, scenario, tls_files, keytab):
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.num_tickets = 0
    context.load_cert_chain(tls_files / "peer.pem", tls_files / "peer.key")
    public_key = x509.load_pem_x509_certificate((tls_files / "peer.pem").read_bytes()).public_key()
    spki = field(public_key.public_bytes(Encoding.DER, PublicFormat.SubjectPublicKeyInfo), 0x30)
    _, key_bits = take_field(spki, 0x30)
    encoded_key = field(key_bits, 3)
    assert encoded_key[0] == 0, "Invalid certificate key bit padding"
    peer_key = encoded_key[1:]
    extended = scenario in {"ntlm-hybrid-ex", "ntlm-denied", "kerberos"}
    listener.settimeout(22)
    sock, address = listener.accept()
    with sock:
        assert address[0] == "127.0.0.1"
        sock.settimeout(17)
        request = bytearray()
        while len(request) < len(REQUEST):
            chunk = sock.recv(len(REQUEST) - len(request))
            if not chunk:
                break
            request.extend(chunk)
        assert request == REQUEST, f"Unexpected negotiation request {request.hex()}"
        confirmation = CONFIRM + struct.pack("<I", 8 if extended else 2)
        sock.sendall(confirmation[:3])
        sock.sendall(confirmation[3:])
        try:
            secure = context.wrap_socket(sock, server_side=True)
        except ssl.SSLError:
            if scenario not in {"untrusted", "wrong-name"}:
                raise
            return "TLS rejected before receiving credentials"
        with secure, secure.makefile("rb") as stream:
            if scenario == "kerberos-bad-password":
                assert stream.read(1) == b"", "JAAS rejection sent unexpected CredSSP data"
                return "JAAS rejected the fixture password"
            check_delegation(secure, stream, scenario, keytab, peer_key)
            if extended:
                secure.sendall(struct.pack("<I", 5 if scenario == "ntlm-denied" else 0))
            if scenario == "ntlm-denied":
                assert stream.read(1) == b"", "Denied session sent unexpected MCS data"
                return "NTLMv2 authenticated and RDP authorization rejected"
            assert stream.read(1) == b"\x03", "Missing post-CredSSP MCS packet"
            return "CredSSP binding, delegated fixture credentials and MCS hand-off"
