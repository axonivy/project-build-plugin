set -euo pipefail

if baseline=$(git describe --tags --abbrev=0 \
  --match 'v[0-9]*.[0-9]*.[0-9]*' \
  --exclude "v$1" --exclude '?*[!0-9.]*' --exclude '*.*.*.*' 2>/dev/null); then
  echo "baseline=refs/tags/$baseline" >> "$GITHUB_OUTPUT"
fi
