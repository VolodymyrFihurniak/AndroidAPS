#!/bin/bash
# Puts out/ into the folder $1 of the branch claude/native-cgm-ci, or of CI_BRANCH. The branch always has one commit, so the
# public repo does not keep old APKs. Used by native-cgm-ci.yml only, drop it before a merge.
set -e
DIR="$1"; WS="$GITHUB_WORKSPACE"; BRANCH=${CI_BRANCH:-claude/native-cgm-ci}
for attempt in 1 2 3 4 5 6; do
  rm -rf /tmp/ci-results && mkdir -p /tmp/ci-results && cd /tmp/ci-results
  git init -q
  git config user.name "github-actions[bot]"
  git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
  git remote add origin "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"
  OLD=""
  if git fetch -q --depth=1 origin "$BRANCH" 2>/dev/null; then OLD=$(git rev-parse FETCH_HEAD); git checkout -q "$OLD"; fi
  git checkout -q --orphan ci
  rm -rf "./$DIR"; mkdir -p "$DIR"; cp -r "$WS/out/." "$DIR/"
  echo "$GITHUB_SHA" > "$DIR/COMMIT"
  git add -A
  git commit -q -m "CI results, last: $DIR of ${GITHUB_SHA}"
  if git push -q --force-with-lease="refs/heads/$BRANCH:$OLD" origin "HEAD:refs/heads/$BRANCH"; then exit 0; fi
  sleep $((RANDOM % 10 + 3))
done
exit 1
