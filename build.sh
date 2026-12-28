#!/usr/bin/env bash
set -euo pipefail
D8="$ANDROID_HOME/build-tools/37.0.0/d8"
ANDROID_JAR="$ANDROID_HOME/platforms/android-37.0/android.jar"

# Compile-time only: the app supplies jsoup at runtime, so it is NOT bundled.
JSOUP_VERSION=1.24.1
JSOUP_URL="https://repo1.maven.org/maven2/org/jsoup/jsoup/$JSOUP_VERSION/jsoup-$JSOUP_VERSION.jar"
JSOUP_JAR="lib/jsoup-$JSOUP_VERSION.jar"

rm -rf out
mkdir -p out dist lib
if [ ! -f "$JSOUP_JAR" ]; then
  curl -fsSL -o "$JSOUP_JAR" "$JSOUP_URL"
  expected=$(curl -fsSL "$JSOUP_URL.sha1" | cut -d' ' -f1)
  echo "$expected  $JSOUP_JAR" | sha1sum -c -
fi
kotlinc api/*.kt src/*.kt -cp "$ANDROID_JAR:$JSOUP_JAR" -jvm-target 11 -d out

# Only source classes go in the bundle; the app already has the API.
mapfile -t classes < <(find out/sources -name '*.class')
"$D8" --release --min-api 24 --lib "$ANDROID_JAR" --classpath out \
  --classpath "$JSOUP_JAR" --output dist/sources.jar "${classes[@]}"

api=$(grep -oP 'SOURCE_API_VERSION = \K[0-9]+' api/SourceApi.kt)
sha=$(sha256sum dist/sources.jar | cut -d' ' -f1)
cat > dist/index.json <<JSON
{
  "apiVersion": $api,
  "bundleVersion": $GITHUB_RUN_NUMBER,
  "file": "sources.jar",
  "sha256": "$sha",
  "sources": [
    { "id": "mangadex", "name": "MangaDex", "class": "sources.MangaDex" },
    { "id": "mangademon", "name": "Manga Demon", "class": "sources.MangaDemon" }
  ]
}
JSON
