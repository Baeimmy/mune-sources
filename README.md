# mune-sources

Sources for the Mune app. One Kotlin file per site, compiled into a single
signed bundle that the app downloads and loads at runtime. A dead or changed
site is fixed here, in one file, without rebuilding the app.

## Layout

    api/SourceApi.kt     the Source interface (copy of the app's; keep in sync)
    src/*.kt             one file per site: MangaDex, MangaDemon
    templates/           starting points, NOT compiled
    build.sh             compiles, packs and writes dist/index.json
    sign.sh              signs dist/index.json (same step as below)
    .github/workflows/   bundle.yml: manual CI run of build.sh
    dist/                index.json, index.json.sig, sources.jar
    lib/                 downloaded jsoup (git-ignored)

## The pipeline

    git switch -c <branch>
    # edit src/<Site>.kt and add it to the sources list in build.sh
    git push -u origin <branch>
    gh workflow run bundle.yml --ref <branch>
    # when the run is green:
    git pull --ff-only
    openssl dgst -sha256 -sign ~/keystores/mune-sources/signing.pem \
      -out dist/index.json.sig dist/index.json
    git add dist/index.json.sig && git commit -m "build: sign bundle" && git push

In the app: Browse, puzzle icon, Sources, paste the raw URL of
`dist/index.json` on that branch, tap Refresh.

- CI builds and commits `dist/` to the branch. It never sees the signing key.
- The key lives on the phone only (`~/keystores/mune-sources/signing.pem`,
  passphrase protected). Never commit it, never put it in CI.
- Every CI run rewrites `index.json`, so every run must be signed again.
  A stale `.sig` shows up in the app as "signature is missing or wrong".
- `bundleVersion` is the CI run number, so it only goes up. The app rejects a
  lower one.
- A branch stays isolated until merged. The app follows whatever branch the
  Index URL names.

## What the app checks before loading (SourceBundleStore.kt)

- The URL is https.
- `index.json.sig` is a valid ECDSA SHA-256 signature of the exact bytes of
  `index.json`, made with the key behind `BUNDLE_PUBLIC_KEY`
  (BundleSignature.kt).
- `apiVersion` equals the app's `SOURCE_API_VERSION` (now 2). Change the
  interface in `api/SourceApi.kt` and in the app together, and bump it.
- `bundleVersion` is not lower than the installed one.
- The jar's SHA-256 matches `index.json`. The jar is at most 5 MiB.
- Each `class` in the index loads and its `id` matches the index entry.

## Writing a source

Implement `Source` from `api/SourceApi.kt` (id, name, search, details,
chapters, pages) in `src/<Name>.kt`, package `sources`, then add
`{ "id": ..., "name": ..., "class": "sources.<Name>" }` to the list in
`build.sh`. Use `src/MangaDemon.kt` as the model for HTML sites and
`src/MangaDex.kt` for JSON APIs.

- An empty query is Popular.
- Series and chapter URLs are paths on the site (for example
  `/manga/Martial-Peak`), not full URLs.
- Return chapters oldest first, like MangaDex.
- Calls block the thread. The app runs them off the main thread.
- Rate limit inside the source (MangaDemon: 600 ms between requests).
- Stop on a challenge page or 403/429/503. Do not retry in a loop.
- Never bypass logins, paywalls, paid chapters, DRM or CAPTCHAs.
- The API has no tags, author, status or dates. Filtering (for example a
  content blocklist) belongs in the app, which must see tags first. That is why
  Doujins is not ported yet.

## Jsoup

HTML sources use jsoup. `build.sh` downloads the pinned version
(`JSOUP_VERSION`), checks it against the SHA-1 published on Maven Central,
compiles against it, and packs only its `org/jsoup` classes into
`sources.jar`. The app needs no copy. If it ever has one, the app's wins.
The build fails if the bundle passes 4 MiB.

## Status (2026-12-28)

- MangaDex: working.
- Manga Demon: browse, details and chapter list confirmed on the phone. Page
  images in the reader not confirmed yet.

## Credits

`src/MangaDemon.kt` follows the selectors of keiyoushi/extensions-source
(src/en/mangademon, commit 820900c), Apache License 2.0.
