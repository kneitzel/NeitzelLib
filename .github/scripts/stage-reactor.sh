#!/usr/bin/env bash
# Build into a fresh private file repository only. Never pass an upload credential.
set -euo pipefail
umask 077
unset GITEA_MAVEN_TOKEN GITHUB_TOKEN GH_TOKEN MAVEN_ARGS
if [[ $# == 0 ]]; then
  scratch=$(mktemp -d "${RUNNER_TEMP:-/tmp}/neitzellib-maven.XXXXXXXX")
  trap 'rm -rf -- "$scratch"' EXIT
  stage="$scratch/stage"
  mkdir "$stage"
  # Even a file-only deployment writes repository metadata alongside dependencies.
  # Use a disposable local repository so setup-java cannot cache that metadata.
  set -- "-Dmaven.repo.local=$scratch/repository"
elif [[ $# == 1 && -z "${GITHUB_ACTIONS:-}" ]]; then
  mkdir -- "$1"
  stage=$(cd -- "$1" && pwd -P)
  shift
else
  echo 'Only a local review can retain a new staging folder.' >&2
  exit 1
fi
destination="review::$(python3 -c 'from pathlib import Path; import sys; print(Path(sys.argv[1]).resolve().as_uri())' "$stage")"
# Keep reactor products out of the local dependency cache, including on CI.
./mvnw -B -ntp "$@" clean deploy -DdeployAtEnd=true -Dmaven.install.skip=true \
  "-DaltDeploymentRepository=$destination" \
  "-DaltSnapshotDeploymentRepository=$destination" \
  "-DaltReleaseDeploymentRepository=$destination"
python3 scripts/nchess_reactor.py "$stage"
