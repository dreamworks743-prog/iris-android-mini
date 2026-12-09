# IRIS Mini — Android

A complete native Android voice assistant: real-time Gemini Live conversation, 21 tools,
108 skill plugins, offline mode, home-screen widget and Quick Settings tile — built from the
IRIS-Mini desktop app (`FRIDAY-App-Source`) plus the transformation plan in
`IRIS-Mini_Android_Transformation_Plan.docx`.

**Version 0.5.0-release · versionCode 5 · Kotlin + Compose · minSdk 26 · targetSdk 36**

---

## Quick start

**Install the APK already built** (in the project root):

```bash
pkg install -y unzip && termux-setup-storage
cd ~/storage/downloads
unzip -o iris-android.zip
cp IrisAndroid/app-debug.apk ~/storage/downloads/IRIS-Mini-0.5.apk
```

Tap it, allow "install unknown apps", install. Then: Settings → paste a Gemini API key →
**TALK**. Header → **Skills** → **Run self-test** to check all 108 plugins on your device.

**Build from source:** open in Android Studio, or `./gradlew :app:assembleDebug`
(JDK 17, Android SDK 36).

---

## Two ways to run

| Mode | Settings | What holds the key |
|---|---|---|
| **Direct** (default) | Gemini API key | The phone. Encrypted with a Keystore-backed AES-256/GCM key. |
| **Relay** (release mode) | Relay URL only, key field empty | Your server. Nothing secret on the device. |

The relay is in `server/` — a 200-line Node WebSocket pipe:

```bash
cd server && npm install
GEMINI_API_KEY=your_key npm start      # :8080, /health, /ws
```

Deploy it anywhere that keeps a WebSocket open (Fly.io, Render, a VPS), point Settings →
Relay URL at it, and the app never touches a secret again.

---

## Architecture

| Concern | File | Notes |
|---|---|---|
| Session ownership | `voice/VoiceSessionService.kt` | Microphone-type foreground service, notification with Stop, survives screen-off |
| Live protocol | `voice/GeminiLiveClient.kt` | Setup frame, audio both ways, tool calls, barge-in, `goAway`, resumption handles, relay-or-direct endpoint |
| Microphone | `voice/AudioCapture.kt` | 16 kHz mono PCM16, 20 ms frames, AEC + noise suppression |
| Playback | `voice/AudioPlayer.kt` | 24 kHz PCM16, flush on interrupt, restartable after reconnect |
| Orchestration | `voice/VoiceSession.kt` | Approval gate, audit, reconnect backoff (1/2/4 s), persona |
| Offline brain | `voice/LocalRouter.kt` + `voice/OfflineVoice.kt` | Regex intents answered on-device; platform STT + TTS |
| Tools | `tools/ToolRegistry.kt`, `tools/DeviceTools.kt` | 21 tools; platform calls isolated in DeviceTools |
| File safety | `tools/Workspace.kt`, `tools/PathGuard.kt` | SAF tree grant; traversal and absolute paths refused |
| Skill library | `powers/PowersCatalog.kt`, `PowersTransform.kt`, `PowersRuntime.kt` | 108 plugins, rewritten in memory, run in QuickJS |
| Storage | `data/IrisDb.kt`, `AuditLog.kt`, `Memory.kt`, `SecureStore.kt`, `Prefs.kt` | SQLite audit + memory; Keystore-encrypted key |
| UI | `ui/VoiceScreen.kt`, `Visualizer.kt`, `PowersDialog.kt`, `Theme.kt` | Compose; approvals, audit log, skills self-test |
| System surfaces | `ui/IrisTileService.kt`, `ui/IrisWidgetProvider.kt` | Quick Settings tile, home-screen widget |

---

## The 108 plugins

Sources ship byte-for-byte unchanged in `app/src/main/assets/powers/`. At call time
`PowersTransform` (1) removes the plugin's own `async fetchJson`, (2) strips `async`,
(3) strips `await`; `PowersRuntime` then evaluates the file in QuickJS with a synchronous
`__irisFetch(url)` bridge backed by OkHttp.

**91 run on Android. 17 are desktop-only** — they call `require(...)` and QuickJS has no
module system. They are detected at catalog time and reported as skipped, not failed.

Verified by `tools/verify-powers.mjs` (also a CI step): all 91 transformed plugins pass
`node --check`. That is the syntax proof; the Skills self-test is the runtime proof on your
phone.

---

## Tests and CI

```bash
./gradlew :app:testDebugUnitTest        # 12 unit tests
node tools/verify-powers.mjs            # transform check across all plugins
```

`PowersTransformTest` asserts, against the real 108 asset files: no `async`/`await` survives,
the local `fetchJson` is gone, `module.exports` and `handler` remain, braces balance, and the
desktop-only set is detected. `PathGuardTest` pins the traversal rules.

`.github/workflows/android.yml` runs the verifier, the unit tests and the APK build on every
push.

---

## Where to change things

| You want to… | Touch |
|---|---|
| Add a skill (no Kotlin) | drop `app/src/main/assets/powers/your_skill.js` — same shape as the others; `fetchJson(url)` is injected, never use `await` |
| Add a tool | `tools/ToolRegistry.kt`: JSON in `DECLARATIONS`, a branch in `execute()`, and `CONFIRM_REQUIRED` if destructive; platform code in `tools/DeviceTools.kt` |
| Change the persona | `VoiceSession.systemPrompt()` |
| Add a zero-cost offline command | `voice/LocalRouter.kt` (regex → tool call) |
| Change look / motion | `ui/VoiceScreen.kt`, `ui/Theme.kt`, `ui/Visualizer.kt` |
| Change default model or voice | `data/Prefs.kt`, or live in Settings |

**Handle with care:** `PowersTransform` (regex over third-party JS), `PathGuard` (security
boundary), `CONFIRM_REQUIRED` (Play-policy boundary), and the manifest permission list.

---

## Security

See `SECURITY.md` for the threat model. Short version: no key in the APK, Keystore encryption
at rest, no plaintext fallback, tool allowlist with confirmation for writes and calls, audit
log for every invocation, microphone foreground service with a visible stop control.

## Play release

`PLAY_RELEASE.md` has the store listing copy, Data Safety answers, permission justifications,
privacy-policy starter text, signing commands and the pre-submission checklist.

---

## What is genuinely still missing

1. **No device run yet.** Everything compiles, 12 tests pass, the APK is verified — but no
   phone has executed this. Run the Skills self-test first; it exercises the riskiest part.
2. **No local LLM.** Offline covers the deterministic command set only.
3. **No assistant role** (long-press-home). Tile and widget exist.
4. **No per-user auth on the relay** — limits are per IP. Add Play Integrity before a public
   launch.
5. **R8 is off** and there is no signing config in the repo; both are in `PLAY_RELEASE.md`.
6. **Transcripts are not persisted**; memory and audit are.
