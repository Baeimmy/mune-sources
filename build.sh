#!/usr/bin/env bash
set -euo pipefail
D8="$ANDROID_HOME/build-tools/37.0.0/d8"
ANDROID_JAR="$ANDROID_HOME/platforms/android-37.0/android.jar"

rm -rf out
mkdir -p out dist
kotlinc api/*.kt src/*.kt -cp "$ANDROID_JAR" -jvm-target 11 -d out

# Only source classes go in the bundle; the app already has the API.
mapfile -t classes < <(find out/sources -name '*.class')
"$D8" --release --min-api 24 --lib "$ANDROID_JAR" --classpath out \
  --output dist/sources.jar "${classes[@]}"

api=$(grep -oP 'SOURCE_API_VERSION = \K[0-9]+' api/SourceApi.kt)
sha=$(sha256sum dist/sources.jar | cut -d' ' -f1)
cat > dist/index.json <<JSON
{
  "apiVersion": $api,
  "bundleVersion": $GITHUB_RUN_NUMBER,
  "file": "sources.jar",
  "sha256": "$sha",
  "sources": [
    { "id": "mangadex", "name": "MangaDex", "class": "sources.MangaDex" }
  ]
}
JSON
