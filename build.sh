#!/usr/bin/env bash
set -euo pipefail
D8="$ANDROID_HOME/build-tools/37.0.0/d8"
ANDROID_JAR="$ANDROID_HOME/platforms/android-37.0/android.jar"

# jsoup is compiled against AND packed into the bundle, so a source never
# depends on the app having it. The app's class loader asks the app first.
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
# Only the real classes: skips the multi-release extras in the jar.
rm -rf lib/jsoup-classes
mkdir -p lib/jsoup-classes
unzip -q "$JSOUP_JAR" 'org/jsoup/*' -d lib/jsoup-classes

kotlinc api/*.kt src/*.kt -cp "$ANDROID_JAR:$JSOUP_JAR" -jvm-target 11 -d out

# Our sources and jsoup go in the bundle; the app already has the API.
mapfile -t classes < <(find out/sources -name '*.class')
mapfile -t jsoup < <(find lib/jsoup-classes/org -name '*.class')
"$D8" --release --min-api 24 --lib "$ANDROID_JAR" --classpath out \
  --output dist/sources.jar "${classes[@]}" "${jsoup[@]}"

size=$(stat -c %s dist/sources.jar)
echo "bundle size: $size bytes"
[ "$size" -lt 4194304 ] || { echo "bundle too large for the app's 5 MiB limit"; exit 1; }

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
