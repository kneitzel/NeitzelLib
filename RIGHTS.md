# Source and distribution review

Run `python3 scripts/check-nchess-rights install` once from this checkout,
then `python3 scripts/check-nchess-rights doctor`. Use the reviewed scripts
from a trusted checkout. Python 3, Git with SSH signing support and OpenSSH
are required. The commands work offline. The diagnostic only checks the local
hooks. Do not replace someone else's hook or configure a different hooks path.

For each commit, inspect the staged diff, sources, terms, credits, intended uses
and unresolved issues. Run `.git/hooks/pre-commit`. Follow the printed command
only after reviewing the actual change. This local record cannot approve a push.

## Before transferring source

The owner must first establish a reviewed base, the checker, independent branch
protection and an authorized public key list at `.rights/allowed_signers` using
a separate administrative review. Never add keys or change the workflow within
a candidate. No production trust has been provisioned here. Publication stays
blocked pending that setup. Never put signing keys or private evidence in Git.

### Initial owner review

Prepare the two public lists outside a candidate change. In
`.rights/allowed_signers` use one line per source reviewer with their
identity, SSH key type and public key. In `.rights/release_signers` use
the identity `nchess-release` followed by the type and public key.
Use plain public keys without options. Never include a private key.
Independently verify both the identity and the SHA-256 fingerprint with
the owner. Inspect the checker and workflows in the same initial review.
Run `python3 scripts/check-nchess-rights trust BASE` on the proposed
administrative commit to show both lists for comparison. A fingerprint
alone does not authorize the signer. Rotate or revoke keys through the
same separate process. Keep production transfers disabled until this
process and the server controls have been independently confirmed.

### Reviewing a candidate

1. Fetch the current target. Start from that exact main revision. Check every
   newly reachable commit including deleted files. Inspect paths, mode changes,
   links, license notices and actual materials. Use the full base and candidate
   IDs with `python3 scripts/check-nchess-rights binding BASE HEAD_ID`.
   The command outputs only a binding. Review all commits before signing.
2. An authorized reviewer adds four descriptive strings `finding`, `evidence`,
   `uses` and `limits` to that JSON. Include a safe public reference and
   explicitly describe any withheld uses. Save as `.rights/review.json` with
   Python JSON formatting `json.dumps(record, sort_keys=True, ensure_ascii=False)`
   plus one LF. Sign a separate commit containing only that file with Git SSH
   signing. The commit signature binds the evidence to its parent and history.
3. Run `python3 scripts/check-nchess-rights verify BASE SIGNED_TIP` in a clean
   checkout using trusted tooling. The local pre-push check uses origin/main.
   It cannot know a later remote change offline. Fetch again before pushing.
   A merge must use the reviewed target as first parent and exactly the reviewed
   second parent's tree. Rebase, squash, conflict resolution or a changed target
   requires new review. Branch deletion and tags need a separate controlled path.
4. Require the exact successful trusted check on the current merge result
   server-side. A missing, skipped, cancelled or stale job cannot authorize
   release. Reject workflow changes until separately reviewed. Recheck main.
   A checkout hook alone cannot enforce server policy.

## Delivery hold

Source approval is distinct from permission to publish binaries, archives,
Maven repositories or course files. No such permission is included. Public
branches also expose old revisions and automatically generated source archives.
Do not publish until the owner has established the separate trusted path and
checked every intended use. The full Maven reactor requires its own inventory
including parent POMs, modules, attachments, metadata and checksums. Direct
snapshot and tagged Maven uploads are on hold. Never supply upload credentials
to candidate builds. Keep build artifacts private until independently cleared.
