#!/bin/sh
# Keeps the pictures of a run as one git blob (on no branch, GitHub removes it later) and names it in the run's notes.
# Get it with: gh api repos/OWNER/REPO/git/blobs/SHA --jq .content | base64 -d | tar xz
set -eu
tar czf /tmp/pictures.tgz -C "$1" .
base64 -w0 /tmp/pictures.tgz > /tmp/pictures.b64
printf '{"encoding":"base64","content":"' > /tmp/blob.json
cat /tmp/pictures.b64 >> /tmp/blob.json
printf '"}' >> /tmp/blob.json
sha=$(gh api "repos/$GITHUB_REPOSITORY/git/blobs" --input /tmp/blob.json --jq .sha)
echo "::notice title=pictures $2::$sha"
