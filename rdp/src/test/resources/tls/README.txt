Loopback-only test PKI. peer.key is an intentionally public fixture key.
peer.pem and expired.pem bind that key to localhost. The test CA's private
key was discarded after signing these fixture leaf certificates.
