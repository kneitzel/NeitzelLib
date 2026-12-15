#!/usr/bin/env bash
set -euo pipefail

fail() {
  printf '::error::%s\n' "$*" >&2
  exit 1
}

record_tag() {
  local tag_object commit
  tag_object=$(git rev-parse --verify "$GITHUB_REF^{tag}")
  commit=$(git rev-parse --verify "$GITHUB_REF^{commit}")
  [[ "$commit" == "$(git rev-parse HEAD)" && "$commit" == "$(git rev-parse "$GITHUB_SHA^{commit}")" ]] ||
    fail 'The annotated tag and event must identify the commit checked out for this build.'
  printf '%s %s\n' "$tag_object" "$commit"
}

verify_tag() {
  local tag_object=$1 commit=$2 remote_object remote_commit
  [[ "$tag_object" =~ ^[0-9a-f]{40}$ && "$commit" =~ ^[0-9a-f]{40}$ ]] ||
    fail 'Expected an annotated tag object and a commit from the build.'
  remote_object=$(gh api "repos/$GITHUB_REPOSITORY/git/ref/tags/$GITHUB_REF_NAME" --jq '.object | select(.type == "tag") | .sha')
  [[ "$remote_object" == "$tag_object" ]] || fail "Remote tag $GITHUB_REF_NAME changed after validation."
  remote_commit=$(gh api "repos/$GITHUB_REPOSITORY/git/tags/$tag_object" --jq '.object | select(.type == "commit") | .sha')
  [[ "$remote_commit" == "$commit" ]] || fail "Remote tag $GITHUB_REF_NAME does not identify the built commit."
}

# Return release metadata, or no output when this tag has no release.
release_metadata() {
  local error_file release
  error_file=$(mktemp)
  if release=$(gh release view "$GITHUB_REF_NAME" --repo "$GITHUB_REPOSITORY" --json isDraft,assets,body 2>"$error_file"); then
    rm "$error_file"
    jq -e 'select(.isDraft | type == "boolean")' <<< "$release"
  else
    local lookup_error
    lookup_error=$(cat "$error_file")
    rm "$error_file"
    [[ "$lookup_error" == 'release not found' ]] || fail "Could not inspect release $GITHUB_REF_NAME: $lookup_error"
  fi
}

maven_deploy_needed() {
  verify_tag "$1" "$2"
  local release
  release=$(release_metadata)
  if [[ -z "$release" ]] || jq -e '.isDraft' <<< "$release" >/dev/null; then
    echo true
  else
    echo false
  fi
}

command=${1:?Expected a release command}
shift
case "$command" in
  record-tag) record_tag ;;
  verify-tag) verify_tag "$@" ;;
  publish) fail "This helper does not publish. Follow the separate release procedure in RIGHTS.md." ;;
  maven-deploy-needed) maven_deploy_needed "$@" ;;
  *) fail "Unknown release command $command" ;;
esac
