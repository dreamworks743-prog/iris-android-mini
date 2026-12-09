# Play release pack

Everything needed to submit, minus the things only you can do (Play account, signing key,
uploading the bundle, and the device test pass).

## 1. Build and sign

```bash
# 1. create a keystore (once — keep it, losing it means losing the app)
keytool -genkeypair -v -keystore iris-upload.jks -keyalg RSA -keysize 4096 \
        -validity 10000 -alias iris

# 2. put the credentials in ~/.gradle/gradle.properties, NOT in this repo
#    IRIS_STORE_FILE=/absolute/path/iris-upload.jks
#    IRIS_STORE_PASSWORD=...
#    IRIS_KEY_ALIAS=iris
#    IRIS_KEY_PASSWORD=...

# 3. build the bundle
./gradlew :app:bundleRelease
# → app/build/outputs/bundle/release/app-release.aab
```

`app/build.gradle.kts` currently ships unminified (`isMinifyEnabled = false`). Before release,
turn minification on and keep `proguard-rules.pro`'s okhttp/okio rules; then test the release
build on a real device, because R8 changes behaviour in ways debug never shows.

## 2. Store listing copy

**Title (30 chars):** `IRIS — voice assistant`

**Short description (80):**
`Talk to your phone. Alarms, calls, files and 108 skills — hands free, in real time.`

**Full description:**

> IRIS is a real-time voice assistant for Android. Hold a conversation at normal speed — it
> listens, answers out loud, and does things on your phone while you talk.
>
> **What it can do**
> • Open apps, websites, Google and YouTube by voice
> • Set alarms and timers, change volume, control your music
> • Look up a contact, place a call, draft a text — you always confirm before anything happens
> • Read and write text files in a folder you choose
> • 108 built-in skills: EMI and SIP calculators, BMI, unit conversion, live crypto prices,
>   dictionaries, world clock and more
> • Answer time, alarms and volume requests **offline**, with no data used
>
> **Built to be trusted**
> • Every tool call is logged, with what it did and whether you approved it
> • Nothing runs without permission: file writes and calls wait for your tap
> • No ads, no analytics, no transcript uploaded anywhere
>
> **Two ways to run**
> • Bring your own Gemini API key — stored encrypted with the Android Keystore
> • Or point it at your own relay server, and no key is stored on the phone at all
>
> IRIS needs a Google Gemini API key or your own relay to answer questions. Offline mode works
> without either.

## 3. Data Safety form — suggested answers

| Question | Answer |
|---|---|
| Does your app collect or share user data? | **Yes** — audio is sent to Google's Gemini API to generate replies. |
| Data types | **Audio** (voice recordings, not stored by us) · **Contacts** (read only when you ask it to call or message someone) · **Files** (only the folder you grant) · **App activity** (local audit log, not transmitted) |
| Is data encrypted in transit? | Yes — TLS 1.3 to the API or your relay. |
| Can users request deletion? | Yes — Settings clears memory; uninstalling removes all local data. |
| Is data shared with third parties? | Audio goes to Google (Gemini API) as the model provider. No other sharing. |
| Is data used for advertising? | No. |

Declare **Contacts** and **Phone** honestly: they are optional and only used for the call and
message tools.

## 4. Permission justifications (Play asks for these)

| Permission | Justification text |
|---|---|
| `RECORD_AUDIO` | Core function: the assistant is voice-driven. Audio streams only while a session is active, shown by a permanent notification. |
| `FOREGROUND_SERVICE_MICROPHONE` | Keeps the voice session alive with the screen off, with a visible notification and a Stop action. |
| `READ_CONTACTS` | Resolves a spoken name to a number for the call and message tools. Optional; the app works without it. |
| `CALL_PHONE` | Places a call the user has just approved on screen. Without it, the dialer opens prefilled instead. |
| `POST_NOTIFICATIONS` | Shows the ongoing session notification and its controls. |

**Not requested, on purpose:** `SEND_SMS` (the app only drafts), `READ_SMS`, `QUERY_ALL_PACKAGES`
(uses `<queries>` instead), `ACCESSIBILITY_SERVICE` (would be a policy risk and is not needed).

## 5. Release checklist

- [ ] Relay deployed with TLS; app's Relay URL set; API key field empty in the shipped build
- [ ] R8 enabled, release build tested on a physical device
- [ ] Signed AAB with an upload key you have backed up
- [ ] `versionCode` incremented (currently 5), `versionName` set (currently `0.5.0-release`)
- [ ] Privacy policy hosted at a public URL and linked in the listing
- [ ] Data Safety form submitted with the answers above
- [ ] Target API 36 — required for new apps since 31 August 2026
- [ ] Device pass on at least: one Pixel, one Samsung, one Xiaomi (battery killers), one
      4 GB floor device
- [ ] Skills → Run self-test on a real device: note pass/fail counts in the release notes
- [ ] Internal testing track first, then closed beta (200), then staged rollout 10 → 50 → 100%

## 6. Privacy policy — starter text

> **IRIS voice assistant — privacy notice**
>
> IRIS processes your voice to answer you. When you start a session, audio is streamed to
> Google's Gemini API (or to the relay server you configured) to generate a response. We do
> not store your audio, and we do not keep transcripts after the session ends.
>
> The app stores, on your device only: your encrypted API key (or relay URL), the facts you
> ask it to remember, a log of the actions it took, and your settings. You can clear the log
> and the memory from the app at any time; uninstalling removes everything.
>
> Contacts are read only when you ask IRIS to call or message someone, and are never
> transmitted. Files are read and written only inside the folder you grant.
>
> No analytics, no advertising identifiers, no third-party trackers.
>
> Contact: your-email@example.com

Replace the contact line, host it, and link it in Play Console.
