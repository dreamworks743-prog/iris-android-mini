# Security notes

Written for whoever maintains this next. Every claim here is about code in this repo, not a
promise about the future.

## What the app holds

| Secret / data | Where it lives | Protection |
|---|---|---|
| Gemini API key (dev mode) | `SharedPreferences`, `api_key_enc` | AES-256/GCM, key generated in the Android Keystore (`SecureStore`), never leaves the device. A phase-1 plaintext key is migrated and deleted on first read. |
| Gemini API key (release mode) | **nowhere** — the relay holds it | Set a Relay URL in Settings and leave the key field empty. |
| Transcript | memory only | Not persisted to disk in this build. |
| Memory facts | SQLite `iris.db` | App-private storage. No encryption yet. |
| Audit log | SQLite `iris.db` | App-private storage, capped at 500 rows, user-clearable. |
| Workspace files | user-chosen SAF tree | Scoped to that one folder; `PathGuard` refuses `..`, absolute paths and URI schemes. |

## Threat model

| Threat | Mitigation in this build | Still open |
|---|---|---|
| APK unpacked, key extracted | No key in the APK. In dev mode the key is Keystore-encrypted at rest. | A rooted device with the app unlocked can still read the decrypted key from memory. The relay removes this entirely. |
| Prompt injection via a tool result | Tools are allowlisted; destructive ones (`write_file`, `call_contact`) need a tap; tool chaining needs a user turn. | A malicious web page read through `open_url` is not parsed by the model — it only opens the browser, so injection surface is small. |
| Model writes outside the workspace | `PathGuard` + SAF grant. | A user who grants the whole internal storage expands the blast radius; the UI does not warn about that yet. |
| Malicious Powers plugin | QuickJS sandbox: no filesystem, no process, only `__IrisBridge.fetch(url)`. 108 shipped plugins are the only ones loadable — there is no runtime download. | `fetch` will happily call any URL the plugin names. Review any plugin you add. |
| Silent microphone capture | Microphone-type foreground service with a permanent notification and a Stop action. | — |
| Transcript or audio leaving the device | Audio goes only to the Live socket (Google, or your relay). Telemetry: none. | The relay operator can see traffic; that is the trust you extend to your own server. |
| Replay / stolen token | Keystore key is device-bound; the relay caps sessions per IP and per session length. | No per-user auth on the relay yet (see `server/README.md`). |
| Cleartext traffic | `targetSdk 36` blocks cleartext by default; no `usesCleartextTraffic` flag. | — |

## Verified vs assumed

- **Verified by unit test:** the Powers transform produces parseable JavaScript for all 108
  plugins, and `PathGuard` refuses traversal, absolute and scheme paths
  (`app/src/test/java/...`).
- **Verified by build:** the APK contains no plaintext key constants; `gradle.properties` in
  this repo carries no proxy credentials.
- **Assumed, needs a device:** Keystore behaviour on your specific OEM, SAF grant persistence
  across reboots, and whether your launcher starts the foreground service from the widget.

## Before a public release

1. Ship with the relay configured and the API key field empty.
2. Add Play Integrity attestation to the relay's `/ws` handshake.
3. Add per-user quotas and minute accounting (`server/README.md` lists what is missing).
4. Encrypt `iris.db` (SQLCipher) or drop transcript-adjacent data from it.
5. Complete a privacy notice under India's DPDP Act 2023 and fill Play's Data Safety form —
   the answers are drafted in `PLAY_RELEASE.md`.
