#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
git pull --ff-only
sha=$(sha256sum dist/sources.jar | cut -d' ' -f1)
grep -q "\"sha256\": \"$sha\"" dist/index.json || { echo "index.json does not match sources.jar"; exit 1; }
openssl dgst -sha256 -sign "$HOME/keystores/mune-sources/signing.pem" -out dist/index.json.sig dist/index.json
git add dist/index.json.sig
git commit -m "build: sign bundle"
git push
