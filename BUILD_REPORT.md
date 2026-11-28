# TUMBA AI — Build & Verification Report

**Date:** 2026-11-24 (Europe/Kiev) · **Updated:** 2026-11-28 (message-flicker root cause fix)
**Project:** `tumba-ai/`
**Package:** `com.tumba.ai` · **Version:** 1.3.0 (versionCode 7)

## Environment

| Item | Value |
| --- | --- |
| OS | Windows 11 amd64 (sandboxed workspace) |
| JDK | Microsoft OpenJDK 17.0.21 LTS (build) · Temurin 21 used by the portable installer |
| Gradle | 8.11.1 (wrapper included and verified) |
| Android Gradle Plugin | 8.7.3 |
| Kotlin | 2.0.21 (Compose compiler plugin, kotlinx.serialization) |
| KSP / Hilt / Room | 2.0.21-1.0.28 / 2.52 / 2.6.1 |
| Android SDK | Platform 35, Build Tools 35.0.0, platform-tools |
| NDK / CMake | 27.0.12077973 / 3.22.1 (installed for the native engine) |
| SDK levels | min 26 · target 35 · compile 35 |
| ABIs | `arm64-v8a`, `x86_64` (`abiFilters`) |

The environment had no preinstalled JDK or Android SDK; both were bootstrapped inside the
workspace. The delivered project uses standard `google()` / `mavenCentral()` repositories and
the checked-in Gradle wrapper.

## Commands run

```bash
gradlew.bat testDebugUnitTest assembleDebug assembleRelease lintDebug --console=plain

apksigner sign --ks %USERPROFILE%\.android\debug.keystore \
  --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android \
  --out dist/tumba-ai-1.3.0.apk app/build/outputs/apk/release/app-release-unsigned.apk

apksigner verify --verbose --print-certs dist/tumba-ai-1.3.0.apk
aapt2 dump badging dist/tumba-ai-1.3.0.apk
zipalign -c -P 16 -v 4 dist/tumba-ai-1.3.0.apk
```

Two sandbox-specific settings remain in `gradle.properties` (`org.gradle.native=false`,
HTTP timeouts) because the agent sandbox blocks Gradle's native file watcher and some long
connections. They do not change app behaviour.

## Results

| Check | Result |
| --- | --- |
| `assembleDebug` | **SUCCESS** |
| `assembleRelease` | **SUCCESS** (unsigned, R8/minify disabled) |
| `testDebugUnitTest` | **48/48 passed**, 0 failures (9 suites) |
| `lintDebug` | **SUCCESS**, 0 errors (78 warnings) |
| Android resources / manifest | Linked successfully; EN + UK parity 295/295 |
| Room schema export | Unchanged: `schemas/.../1.json` and `2.json` |
| APK signature | Debug certificate, schemes v2 + v3 — `apksigner verify` passes |
| Native engine in APK | `libtumba_llama.so` present for `arm64-v8a` and `x86_64` |
| 16 KB page alignment | `zipalign -c -P 16` reports all libraries OK |
| APK identity | `versionName='1.3.0'`, `versionCode='7'`, `minSdk 26`, `targetSdk 35` |

### Unit tests (48)

| Suite | Tests |
| --- | --- |
| `MarkdownParserTest` (headings, lists, quotes, divider, **tables**, inline) | 7 |
| `SseAccumulatorTest` | 5 |
| `ProviderParsingTest` (incl. 404 → model-not-found) | 6 |
| `OpenAICompatibleProviderTest` (MockWebServer, real OkHttp + SSE) | 4 |
| `ModelCatalogTest` (incl. retired-model normalisation) | 5 |
| `GeminiModelParserTest` (models.list filtering/metadata) | 4 |
| `LocalModelCatalogTest` (download catalogue invariants) | 5 |
| `ChatInitializationTest` (state restoration, send/stop/regenerate wiring, streaming isolation) | 7 |
| `ChatScrollTest` (tail-follow overflow maths, content-padding, user-scrolled-up guard) | 5 |

The provider test exercises: request path (`/v1/chat/completions`), `Bearer` auth header,
streamed deltas, usage parsing, image data-URL payload, vision-capability rejection and
401 → invalid-key mapping. Gemini discovery parsing is covered separately with synthetic
`models.list` payloads. `LocalModelCatalogTest` guards the curated download list (unique IDs,
HTTPS `.gguf` URLs, plausible sizes, lookup by ID).

## Artifacts

| Artifact | Path | Size | SHA-256 |
| --- | --- | --- | --- |
| Installable APK (debug-signed) | `dist/tumba-ai-1.3.0.apk` | 26,882,463 bytes | `015522259B6A7B4B8B42EA5E8A4F582EDA0385860925120720CDEC9DDFB00546` |
| Unsigned release APK | `dist/tumba-ai-1.3.0-unsigned.apk` | 26,837,096 bytes | `25A64F077F9A395E2FECDE131F427AC99662817AA8AD15A0471FF8797DACEF6B` |

The installable APK is the release build (non-debuggable, optimized resources) signed with the
same debug keystore as 1.1.0–1.2.1:

```text
Signer #1 certificate DN: C=US, O=Android, CN=Android Debug
Signer #1 certificate SHA-256: 772b39d4eec25b10767a3f5af931c2e0e776ec3441343957ca9d8db3f6a2806d
Verified using v2 scheme: true
Verified using v3 scheme: true
```

`aapt2 dump badging` confirms: package `com.tumba.ai`, label `TUMBA AI` (also `uk`),
versionName `1.3.0`, versionCode 7, locales `--_--`, `uk`, native code `arm64-v8a`, `x86_64`,
launcher icon `res/IG.xml` (the obfuscated adaptive-icon XML). The APK contains no model
weights.

## What changed in 1.3.0

Design-only release. The AI engine, providers, storage schema, crypto and networking were not
modified; only Compose UI, navigation, resources and small view-model helpers.

### 1. Black & Silver identity

- `theme/Color.kt`: graphite/near-black dark palette (`#0B0B0C`, `#151517`, `#1D1D20`,
  `#F2F2F2`, `#929296`, `#BFC0C4`) plus a monochrome paper palette for the light theme.
- `theme/Theme.kt`: dark and light Material 3 schemes on the new tokens, dark theme as the
  default (`ThemeMode.DARK`, with `fromStorage` fallback), system-bar icon appearance follows
  the selected theme. Brand-gradient helpers were removed from the chrome.
- `theme/Type.kt`: Claude-like type scale with a dedicated monospace style for code.
- Light theme launch window fixed: `values/colors.xml` is white, `values-night/colors.xml`
  stays `#0B0B0C`, and `values/themes.xml` uses dark system-bar icons.

### 2. Logo and launcher icon

- New vector mark `drawable/ic_tumba_mark.xml`: upright geometric "T" crossed by a tilted
  orbital ring; the ring is split into a back arc, the letter, and a front arc so it passes
  behind and in front of the T. Brushed-silver gradients and a polished top-edge highlight.
- `drawable/ic_launcher_foreground.xml` (same artwork inside the 66 dp safe zone) and
  `drawable/ic_launcher_monochrome.xml` (ring behind the T so the silhouette stays readable).
- Adaptive icons: `mipmap-anydpi` and `mipmap-anydpi-v33` (regular + round), background
  `#0B0B0C`. Legacy PNG icons were deleted.
- The mark is used in the chat header, as the assistant avatar, in the drawer, and as the
  wordmark in Settings.
- Render check performed in Chromium via `tools/logo-preview/preview.html` at 260/96/48/24 px,
  under circle and rounded-square masks; the letter is vertical in every size.

### 3. Chat screen

- Slim header: drawer button, small mark, conversation title with the active model name
  underneath (tap opens the model picker), new chat, and overflow menu with **rename,
  pin/unpin, share, delete**.
- Empty state: centred greeting "How can I help?" / «Чим я можу допомогти?», subtitle,
  setup card when no model or key is configured, and compact suggestion chips in a `FlowRow`.
- Composer: large rounded field, attachment button, multiline text (up to 6 lines),
  send button that becomes Stop while generating, attachment thumbnails with remove.
- Model picker: `ModalBottomSheet` fed by `ChatViewModel.availableModels`, names only,
  check mark on the active model, link to model management. Selecting a model writes
  `ActiveModel` through the existing settings repository.
- API errors: snackbar notices plus a compact in-chat card with a short description, the
  technical cause when available (truncated, no stack traces), Retry and dismiss.
- Message list: light item animation, auto-scroll while streaming when the user is at the
  bottom (paced to one scroll per drawn frame), image preview dialog.

### 4. Messages and Markdown

- User messages: compact right-aligned graphite bubbles, attachment strip, copy and edit.
- Assistant messages: TUMBA avatar, `API` / `LOCAL` provenance badge, rich Markdown,
  Claude-style generating dots, and a compact action row: copy, thumbs up/down, share,
  regenerate. Ratings persist locally in `SharedPreferences`
  (`MessageFeedback.kt`) — no Room schema change.
- Editing a user message rewrites it, removes the messages that followed, and regenerates.
- Markdown: added table parsing (`MarkdownBlock.Table`) and a table renderer with horizontal
  scrolling; code blocks keep the language label, copy action, monospace text and horizontal
  scrolling.

### 5. History drawer

- New chat, search (titles and message text via SQL `LIKE`), pinned section, date groups
  (today, yesterday, previous 7 days, older), selected-row highlight, settings footer.
- Per-chat menu: pin/unpin, rename, share, delete. Sharing builds a plain-text transcript in
  `ui/util/Transcript.kt`, reused by the chat header and the drawer.
- Adaptive width (`widthIn(max = 322.dp)`), solid silver accents instead of gradients.

### 6. Settings and models

- Settings reorganised into five sections: **API & providers**, **Local models**,
  **Generation parameters**, **Appearance**, **App info**, plus the existing data/privacy card.
- API keys, providers, system prompt, temperature, context window, streaming, theme and
  language remain unchanged functionally.
- Model lists show names only; technical metadata was removed from rows.

### 7. Localization and versioning

- 19 new EN/UK strings (greeting, chips, model picker, edit/resend, feedback, share, error
  card, settings sections); parity is 295/295.
- Version bumped to 1.3.0 / versionCode 7 so the build installs over 1.2.x.

### 8. Streaming flicker — root cause and fix (post-build, revised 2026-11-28)

The 1.3.0 state-isolation work (separate `streamingText`, 33 ms UI throttle, conflated
`snapshotFlow`) removed the *recomposition* of the whole screen, but the reported flicker of
**both** user and AI bubbles during LOCAL generation remained. The remaining cause was in the
lazy-list animation machinery, confirmed against the Compose Foundation 1.7.5 sources
(`LazyListState.kt`, `LazyLayoutItemAnimator.kt`, `LazyLayoutItemAnimation.kt`):

1. The tail-follow effect called `listState.scrollToItem(lastIndex)` after every frame's
   streamed delta. `scrollToItem` routes to `snapToItemIndexInternal`, which compares the
   requested index with the current `scrollPosition.index` (the first visible item) and calls
   `itemAnimator.reset()` whenever they differ. Requesting the *last* index almost always
   differs, so the animator was reset on every streaming frame.
2. `reset()` calls `release()` on every item animation and clears `keyToItemInfoMap`; the next
   measure therefore builds fresh `ItemInfo`s and, because `animateItem()` was on every bubble,
   `animateAppearance()` ran for **all visible items**. That method unconditionally sets
   `layer.alpha = 0f` and animates back to 1 with `spring(StiffnessMediumLow)`.
3. Resetting again on the following frame restarted the fade from 0, so every visible bubble —
   the user's question and all earlier answers — was held in a dimmed alpha instead of settling.
   That is the flicker the device showed; it was never limited to the streaming bubble.

Fix:

- The live text still lives in `ChatViewModel.streamingText`, coalesced to ~30 fps, out of
  `ChatUiState`; persistence keeps its 450 ms cadence and the final text is flushed in the same
  state change that clears the override (`applyAssistantResult`).
- Tail-follow now measures the real overflow (`ChatScroll.tailOverflowPx`) and calls
  `listState.scrollBy(overflow)`. A raw scroll never touches `snapToItemIndexInternal`, so it
  cannot reset the item animator, and it keeps the **bottom** of a long answer in view instead
  of pinning the last item's top. The effect still runs at most once per drawn frame and does
  nothing when the user has scrolled away from the tail.
- `Modifier.animateItem()` was removed from the message list entirely, so no item carries
  list-wide appearance/placement animations. New messages keep their fade-in through a
  per-item `Animatable` alpha keyed by message id and `graphicsLayer`; ids are recorded in a
  `remember`ed set so a re-measure, scroll or recomposition can never replay the fade.
- `Message` is now `@Immutable` (all fields `val`, attachment lists are always replaced, never
  mutated in place), so bubbles can be skipped while Room re-emits the same rows every 450 ms.
- Scrolling on append (first load, bulk change, one appended message) keeps using
  `scrollToItem`/`animateScrollToItem`, but it is now harmless: no bubble has a lazy-item
  animation left to reset, and the item fade is independent of the animator.
- Regression tests: `ChatScrollTest` (5 tests) covers the overflow maths, bottom content
  padding, the scrolled-up guard and the empty list; `ChatInitializationTest` still asserts a
  streamed delta changes only `streamingText` and leaves the `ChatUiState` instance untouched.

## What is verified

- Full Kotlin/Java compilation, KSP processing, Hilt graph, Room DAO queries, resource linking
  for both locales.
- 48 JVM tests, including a real OkHttp/SSE pipeline against MockWebServer, the streaming-state
  isolation regression test and the new tail-follow scroll tests.
- Native engine libraries present for `arm64-v8a` and `x86_64` inside the signed APK, with
  16 KB page alignment.
- APK identity, icon resources (`drawable/ic_tumba_mark`, `drawable/ic_launcher_foreground`,
  `drawable/ic_launcher_monochrome`, `mipmap/ic_launcher*`) and debug signature verified with
  `aapt2`, `apksigner` and `zipalign`.
- Brand mark rendered and inspected visually at launcher, header and avatar sizes.

## What is **not** verified (honest limits)

1. **No device or emulator run.** UI behaviour, navigation, IME insets, SAF pickers, Keystore
   encryption, process-death restoration and actual token streaming on a phone were not
   exercised at runtime (no `adb` device in this environment). **The streaming-flicker fix in
   section 8 was validated against the Compose Foundation sources and by unit tests, but still
   needs a hands-on check on a device** (`adb install -r dist/tumba-ai-1.3.0.apk`, then generate
   short and long LOCAL answers and scroll during generation in both themes).
2. **The native library was never executed here.** It links and exports the expected JNI
   symbols, but actual model loading and token generation still need a runtime check
   (`adb install -r dist/tumba-ai-1.3.0.apk`).
3. **No live provider calls.** No API keys were available; Gemini/DeepSeek/custom HTTP+SSE is
   mock-tested, not exercised against the real services.
4. **No full model download was executed here.** The catalogue URLs return HTTP 200 with the
   expected `Content-Length`, but a 0.5–2 GB transfer and its resume path were not run.
5. **Instrumented tests** are not included (no emulator).
6. **The v1 → v2 migration** was not executed against a real v1 database; it is covered by
   Room schema export and code review.
7. **The shipped APK uses the debug certificate.** It installs over previous debug-signed
   builds; Play distribution needs a production keystore.

## Lint

`lintDebug`: **0 errors and 78 warnings**. The dominant categories are unused strings kept for
future screens, `PluralsCandidate` and a `UsableSpace` suggestion. No API-level or
dependency-version errors remain. `lintVitalRelease` runs as part of `assembleRelease`.

## Earlier releases

### 1.2.1 / 1.2.0

Design-only releases that moved chat to a full-screen layout with a history drawer, moved all
model management into Settings, simplified message bubbles and added the first Black & Silver
theme pass. Version 1.2.1 carried the same redesign with versionCode 6.

### 1.1.1 — local engine fix

`dist/tumba-ai-1.1.0.apk` was built without `libtumba_llama.so`, so `System.loadLibrary` failed
and the engine reported "unavailable". Fixes:

- the library is built and packaged for `arm64-v8a` (6,600,224 bytes) and `x86_64`
  (7,247,624 bytes);
- `packaging.jniLibs.keepDebugSymbols` keeps the prebuilt untouched, so assembling never needs
  an NDK;
- `AiError.LocalEngineUnavailable(detail)` now reports device ABIs, which ABI folders inside the
  installed APK carry the library, and the `UnsatisfiedLinkError` message;
- versionCode 4.

### 1.1.0 — local AI and downloads

- JNI bridge `app/src/main/cpp/tumba_llama.cpp`: mmap model load, chat template from the model,
  top-k/top-p/temperature/repeat-penalty sampling, UTF-8-safe streaming, cancellation between
  tokens, prompt truncation, RAII cleanup.
- `LlamaCppEngine` keeps the model handle across requests, serialises generation, exposes
  `unload()` and reports `LocalEngineStatus.Unavailable` when the library is missing.
- Curated GGUF catalogue (Qwen 2.5 0.5B/1.5B/3B, Llama 3.2 1B, Q4_K_M) with resumable
  downloads, free-space checks, GGUF magic validation and atomic rename.
- One-command installers (`install.ps1` / `.bat` / `.sh`) that bootstrap JDK + SDK, build the
  APK, optionally build the native engine, install and launch.
