# Maven publishing with Gitea Actions

NeitzelLib runs its source CI on GitHub Actions and uses Gitea for Maven
packages. This example uses the same Maven settings in a source repository
hosted on Gitea.

Enable Actions in the Gitea repository and protect `main` and `v*` tags. Register
a runner with the `macos-arm64:host` label on an ARM64 Mac with a desktop session,
JDK 25 with JMODs, Git, Node.js, `curl` and `jq`. Add a `GITEA_MAVEN_TOKEN` secret
with package write access. Adjust the registry URL in the parent POM if using a
different package owner. The release job uses the built-in job token with
repository contents write permission. [Gitea Actions setup](https://docs.gitea.com/usage/actions/quickstart/) · [Runner labels](https://docs.gitea.com/runner/labels/) · [Job token permissions](https://docs.gitea.com/usage/actions/token-permissions/)

Save this example as `.gitea/workflows/maven.yml`. A merge updates `main` and
triggers the snapshot job. An annotated release tag triggers a separate job
that builds the reactor, deploys to Maven and attaches the native macOS app
image to a Gitea release.

```yaml
name: Maven publishing

on:
  push:
    branches: [main]
    tags: ['v*']

permissions:
  contents: read

jobs:
  snapshot:
    if: gitea.ref == 'refs/heads/main'
    runs-on: macos-arm64
    steps:
      - uses: https://github.com/actions/checkout@v4
        with:
          fetch-depth: 0
          persist-credentials: false

      - name: Choose snapshot deploy or verification
        id: publication
        shell: bash
        run: |
          version=$(./mvnw -q -N help:evaluate -Dexpression=project.version -DforceStdout)
          if [[ "$version" == *-SNAPSHOT && "$(git rev-parse HEAD)" == "$(git rev-parse origin/main)" ]]; then
            echo 'snapshot=true' >> "$GITHUB_OUTPUT"
          fi

      - if: steps.publication.outputs.snapshot != 'true'
        run: ./mvnw -B -ntp clean verify

      - if: steps.publication.outputs.snapshot == 'true'
        shell: bash
        env:
          GITEA_MAVEN_TOKEN: ${{ secrets.GITEA_MAVEN_TOKEN }}
        run: |
          test -n "$GITEA_MAVEN_TOKEN"
          ./mvnw -B -ntp --settings .github/maven-settings.xml \
            clean deploy -DdeployAtEnd=true -Dmaven.deploy.skip=releases

  release:
    if: startsWith(gitea.ref, 'refs/tags/v')
    runs-on: macos-arm64
    permissions:
      contents: write
    env:
      REF: ${{ gitea.ref }}
    steps:
      - uses: https://github.com/actions/checkout@v4
        with:
          fetch-depth: 0
          persist-credentials: false

      - name: Validate the release tag
        shell: bash
        run: |
          version=$(./mvnw -q -N help:evaluate -Dexpression=project.version -DforceStdout)
          [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
          [[ "$REF" == "refs/tags/v$version" && "$(git cat-file -t "$REF")" == tag ]]
          git merge-base --is-ancestor HEAD origin/main

      - name: Test and deploy to Maven
        shell: bash
        env:
          GITEA_MAVEN_TOKEN: ${{ secrets.GITEA_MAVEN_TOKEN }}
        run: |
          test -n "$GITEA_MAVEN_TOKEN"
          ./mvnw -B -ntp --settings .github/maven-settings.xml \
            clean deploy -DdeployAtEnd=true -Dmaven.deploy.skip=snapshots

      - name: Attach the app image and publish the release
        shell: bash
        env:
          RELEASE_API: ${{ gitea.api_url }}/repos/${{ gitea.repository }}/releases
          RELEASE_TOKEN: ${{ gitea.token }}
        run: |
          tag=${REF#refs/tags/}
          archive="PersonDesk-$tag-macos-arm64.zip"
          ditto -c -k --keepParent fx-example/target/app/PersonDesk.app "$archive"

          notes=$(git for-each-ref --format='%(contents)' "$REF")
          payload=$(jq -n --arg tag "$tag" --arg notes "$notes" \
            '{tag_name: $tag, name: $tag, body: $notes, draft: true}')
          release_id=$(curl -fsS -H "Authorization: token $RELEASE_TOKEN" \
            -H 'Content-Type: application/json' --data "$payload" "$RELEASE_API" | jq -er '.id')
          curl -fsS -H "Authorization: token $RELEASE_TOKEN" \
            -F "attachment=@$archive" "$RELEASE_API/$release_id/assets?name=$archive" >/dev/null
          curl -fsS -X PATCH -H "Authorization: token $RELEASE_TOKEN" \
            -H 'Content-Type: application/json' --data '{"draft":false}' "$RELEASE_API/$release_id" >/dev/null
```

To build on multiple Gitea workers, give each native host a separate label and
use a matrix to run `./mvnw -B -ntp -pl fx-example -am clean package` on each
runner. Transfer the archives with artifact actions compatible with your Gitea
runner and server. Make the publishing job depend on the matrix so it performs
one Maven deployment and attaches all the archives to one release. The GitHub
workflow shows that job structure and the archive commands for each platform.
[GitHub workflow](../.github/workflows/release.yml) · [Gitea artifacts](https://docs.gitea.com/usage/actions/artifacts/) · [Gitea release API](https://docs.gitea.com/api/operations/repo-create-release/) · [Gitea release attachment API](https://docs.gitea.com/api/operations/repo-create-release-attachment/)
