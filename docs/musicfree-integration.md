# MusicFree integration

This change imports the MusicFree-compatible music portion of Listen Time
v0.1.3, revision `960dfd2dc20e801bf1f1a6dee23cfeeeed50d010`.
The listening protocol, account ledger, upstream application UI, player and download manager are not copied. TingXia
uses its existing Media3 service and Room library, with native discovery, cache,
download and lyrics additions described in [music-expansion.md](music-expansion.md).

## Imported source and build

- `core/musicfree-model`: the music portion of upstream `core/model/Media.kt`.
- `core/musicfree-plugin`: upstream `core/plugin`, adapted to OkHttp 4 and coroutines 1.9.
- `tools/plugin-runtime`: upstream build inputs and lockfile. The bundled assets
  remain committed, so normal Android builds require no Node installation.
- `core/quickjs`: the published QuickJS 1.0.18 Android Kotlin source bridge,
  recompiled with Kotlin 2.0.21. Gradle extracts JNI libraries from its matching
  AAR and excludes its Kotlin 2.4 class files. Kotlin atomics are adapted to
  equivalent Java atomics; upstream JNI consumer rules are retained.

No Android SDK or application-wide Kotlin upgrade is required. The native
engine retains interruption and evaluation deadlines; older Kotlin-compatible
alpha artifacts do not provide these controls. Each plugin has its own JS
context, a 64 MiB memory limit, 1 MiB stack and 30 second evaluation deadline.
The plugin network client is separate from the application's platform accounts.

## Data and source removal

The native Bilibili provider, search, video/share import, part selection, account UI and playback adapter have been removed. Old songs are retained as data, with no playback compatibility adapter; users can search and add them again through plugins. Legacy platform identifiers remain only as storage labels. Plugin identities percent-encode both the
plugin name and song ID to avoid delimiter collisions. The plugin's original
JSON object is preserved, including opaque fields required for later media and
lyric requests; data is limited to 32 KiB per song. Invalid or mismatched
identities are rejected before library/queue/backup use.

Database migration 15 → 16 adds a nullable `pluginData` column; 16 → 17 adds
playlist cover and sort order; 17 → 18 adds remote collection and seen-song history. These migrations preserve existing songs, playlists and
queues. Queue codecs continue reading old snapshots. Backup v6 stores plugin
songs, source code, subscriptions, parameters, enabled/order/alternative settings,
online favorites, manual lyrics, incremental playlist subscriptions and audio effect preferences; it reads v1–v5. Older
backup versions cannot be used to label plugin songs. Audio files, caches and
download tasks are not included. Online playback after restoration still depends
on the restored plugin and its credentials being usable. Local music uses private copies with SHA-256 identities; audio needs to be reimported after cross-device restoration.

Aggregate search compares sources and advertised qualities while preserving live/remix recordings. Online playlists use additive transactional sync and keep manual removals. Completed downloads can be exported to MediaStore or SAF; individual playlist files share metadata without source account variables or local artwork paths. Source health retains recent operation outcomes, while daily version probes only announce updates. The playback service owns optional desktop lyrics and music-only output profiles, equalizer and loudness attenuation.

The playback source resolves plugins asynchronously before Media3 selects the
extractor or manifest format. HLS/DASH use the real manifest and segment URLs,
and all media requests use plugin headers. User retry re-resolves the source.
Initial resolution skips a default tier absent from the song's advertised capabilities. For example, a master default with lossless as the highest advertised tier requests lossless first, without changing the default. Advertised tiers are tried before lower common safety tiers, since capability metadata can be incomplete. Each attempt has a timeout of at most 12 seconds, sharing a 40-second budget across all candidates within the source's 45-second deadline. A per-tier timeout proceeds to the next candidate; cancelling playback or the overall deadline cancels resolution. Manual quality switches remain exact requests and restore the previous tier on failure.
Search displays the highest quality advertised in the original song JSON. Results appear immediately; when quality is absent, up to four concurrent getMusicInfo calls fill it in progressively with a six-second per-song timeout. Failures leave the result visible with unknown quality, and obsolete detail responses cannot overwrite a newer query. The player can switch the requested quality while preserving position, playing/paused intent, queue, shuffle order and repeat mode. A failed switch reloads the previous quality and does not change the default preference. Successful switches save the default. Audio format information comes from Media3's decoded input format, separately from the requested tier. The wrapper keeps the queue's request URI in its timeline; signed URLs stay inside the child media source.

Plugin browsing and music downloads are now implemented; see the expansion
notes for the validated scope and format limits. Ximalaya remains out of scope.
The app embeds the common subscription URL:
`https://hebijunge.github.io/musicfree-plugins/sub/padao/main.json`.
On the first music visit it registers the subscription and downloads its seven plugins. Progress and retry are available in search and management. A persistent marker is written only after all installations succeed. Once seeded, later user removals or disabled sources are respected. Concurrent visits serialize seeding. Third-party plugin JS is downloaded from the subscription, not included in the APK. Users can also import custom files, links and subscriptions. Individual failures do not stop remaining imports; relative plugin URLs resolve against the subscription URL.

HTTPS remains the network default. The `qqmusic.qq.com` media CDN has a scoped
HTTP exception because the actual QQ plugin returns some HTTP media URLs.
Other HTTP-only endpoints may need their own explicit network configuration.

## Validation

Use the repository's normal Gradle commands:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest
```

The plugin integration device tests use a local MockWebServer and a synthetic
MusicFree fixture. They cover axios/crypto-js, import and persisted parameters,
search, opaque song fields, saving to a playlist, queue restoration, plugin
lyrics, real WAV and HLS playback with request headers, disabled-source
handling, and native interruption followed by engine reuse. They contact no
content platform and use isolated files and preferences. The HLS audio
fixture is generated from a 3-second synthetic sine wave with ffmpeg. Additional isolated tests cover built-in seeding failure/retry, concurrent installation, respecting user removal after restart, and live Media3 quality switches with a 30-second synthetic WAV, including failure recovery, paused position, playing intent, shuffle, repeat and plugin headers.

A separate opt-in device smoke check accepts `-e pluginSubscription <json-url>`.
It imports the supplied live subscription into isolated storage, searches each
usable source and verifies that at least one real song starts playback. It is
skipped in normal test runs, since external services change independently.

Unit tests cover stable identities, original data round-trips through storage,
queue and backup, corrupted objects, and old backup formats. Device migration
tests validate schemas 16 and 17 while preserving old data.

### Earlier integration checks (2026-12-07, before source removal and player quality switching)

- JVM suite: 279 tests, 277 passed, 2 opt-in live probes skipped.
- API 35 arm64 device: 5 plugin tests passed, including the opt-in live
  subscription check; 25 migration and existing music storage/media-item tests
  passed.
- The supplied common subscription installed all 7 sources. Searches for
  `晴天` returned results from QQ, Kuwo, Kugou, Migu, Netease, Qishui and the
  MusicFree Bilibili plugin. QQ playback started and its position advanced.
- UI check: the common subscription shortcut filled the editable dialog,
  all 7 plugins and the subscription persisted, QQ search for `周杰伦`
  returned 10 results, and `晴天` saved and played through TingXia's player
  with lyrics. Playback was paused after validation.
- Debug lint: 0 errors, 7 warnings. QuickJS arm64 ELF load segments have
  16 KiB alignment.
- Debug and Release/R8 builds completed successfully. The minified APK was
  signed with the public CI key only for a device smoke check; it imported
  the live subscription, displayed offline license texts, searched QQ and
  saved/played `晴天` with playback advancing beyond 20 seconds. The normal
  Release output remains unsigned when release signing credentials are absent.

These checks do not establish that every song, quality or all 55 plugins in
the full subscription will work. The subscription list, proxy cache and
plugin source versions can differ and change over time.

## Initial quality integration validation (2026-12-08, before expansion)

- JVM suite: 257 tests passed, including advertised quality aliases, absent/unavailable metadata and stale detail response cancellation.
- API 35 arm64: the 31-test plugin, music metadata and migration suite passed (the opt-in external test is skipped without its URL). Built-in seeding failure/retry, concurrent visits and removal after restart passed. A live Media3 fixture confirmed paused position at 7 seconds, queue entry identity, shuffle order and repeat mode through quality switches, 404 fallback, and playing intent on a subsequent successful switch.
- Separate live subscription test passed: all 7 common sources installed and all 7 returned search results; QQ playback advanced.
- UI validation: built-in seed marker persisted, QQ search progressively displayed highest quality (including master), and the current player switched from standard MP3 128 kbps to high MP3 320 kbps and lossless FLAC 44.1 kHz. Switching while paused kept the paused state. The UI distinguishes requested quality from actual format. Evidence is locally stored under ignored `docs/test-evidence/quality-final-*`.
- Debug APK, Android test APK and final Release/R8 APK built successfully. Debug lint completed with 0 errors and 7 warnings. One final release run was cancelled after its client disconnected; the unchanged build succeeded on retry. The Release output remains unsigned without release credentials. The debug device was left paused, with its original standard quality restored after testing.

## Licensing

See root `LICENSE` and `NOTICE`, `third_party/listen-time` and
`third_party/quickjs`. The application includes offline license texts and
actual npm dependency notices in `app/src/main/assets/licenses`.

## Music expansion validation

The latest bug audit and regression results are recorded in [music-bug-audit.md](music-bug-audit.md).

The latest expansion results and UI checks are recorded in
[music-expansion.md](music-expansion.md). Test-only MP3/FLAC/M4A assets are
one-second sine waves generated with ffmpeg; no downloaded music is bundled.

## Default quality fallback validation (2026-12-08)

- All 279 JVM tests passed, including six new resolution tests for unsupported defaults, stale/unknown capabilities, per-tier timeouts, the overall deadline and cancellation.
- Eight targeted API 35 arm64 device tests passed: the seven-test expansion suite and the existing manual quality-switch regression. A real QuickJS plugin and Media3 player confirmed that a master default with lossless-only capabilities never requests master, plays lossless, and preserves the default through retry and queue restoration. Another plugin that advertises master but never answers falls back to lossless and starts playback. Existing offline playback, download continuation and exact manual-switch recovery also passed.
- Debug, Android test and Release/R8 APK builds succeeded. Debug lint reported 0 errors, 12 warnings and 1 informational finding. Release remains unsigned; the installable Debug APK was updated on the test device. All regression playback used isolated storage and synthetic audio.
