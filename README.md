# GamChat

**The Gambia's first AI agent — voice-first, offline-capable, built for Senegambia.**

GamChat is a native Android chat and voice agent. It combines the thing chat apps get
wrong about African languages (cloud-only voice, English-only speech) with the thing
voice apps get wrong (no reasoning, no tools). The result:

- a **cloud agent** that can reason, call tools and ask for approval, and
- **on-device voice** for Wolof, Mandinka, Pulaar, Jola-Fonyi, Soninke, French
  and English, installed as downloadable language packs.

This repository is the full Android source. It ships **no models and no APK** — build
it yourself or let CI build it.

---

## What works today (v0.1.0)

| Area | Status |
|---|---|
| Chat UI (Compose, streaming replies) | ✅ |
| Any OpenAI-compatible LLM API (OpenAI, OpenRouter, Groq, Together, Ollama, vLLM) | ✅ |
| Streaming over SSE, tool-call loop | ✅ |
| Device tools: time, battery, contacts, calendar, SMS, phone call, location, alarm, app open, share | ✅ |
| Approval cards for writes (SMS, call, calendar) | ✅ |
| API key encrypted with Android Keystore | ✅ |
| Voice input via the device speech recognizer | ✅ |
| Voice output via platform TTS | ✅ |
| On-device VITS/ONNX TTS pack runner | ✅ (pack format below) |
| Model-pack manager: catalog, install, SHA-256, progress, delete, manifest URL | ✅ |
| On-device Wolof ASR pack engine | ⛔ next milestone |
| Offline LLM replies | ⛔ next milestone |
| Connectors (email, web), cloud computer, payments | ⛔ roadmap |

Voice input uses Android's recognizer, which is cloud-backed on most phones. The offline
path (Whisper int8 / sherpa-onnx) is the next milestone; the capture pipeline and UI are
already in place (`audio/AudioRecorder.kt`, `asr/PlatformAsrEngine.kt`).

---

## Why it is built this way

Two reference products, studied from their shipped APKs:

- **Hark** (`com.hark.android`) — a cloud agent: SSE chat, MCP device tools, approval
  cards, connectors, a cloud computer. Voice is server-side.
- **ToBe SAID Pro** (`ai.lookbe.ttspro`) — a fully on-device TTS engine delivered as a
  Play Asset Delivery language pack. No agent, no ASR.

GamChat keeps Hark's **agent contract** (streaming chat, tools, approvals) and ToBe
SAID's **model-pack pattern** (small APK, downloadable per-language voice models), but
implements both natively in Kotlin/Compose.

More: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Build

Requirements: JDK 17, Android SDK 35, Android 8.0+ device (minSdk 26).

```bash
./gradlew assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

Or open the project in Android Studio and press Run. The `gradle/wrapper` is included.

CI (GitHub Actions) builds a debug APK on every push:
`.github/workflows/android.yml`.

---

## Configure the agent

1. Open **Settings**.
2. Set **Base URL**, **API key** and **Model**.
3. Tap **Test connection**, then **Save**.
4. (Optional) Tap **Grant tool permissions** to enable contacts, calendar, SMS, calls
   and location.

Examples:

| Provider | Base URL | Model |
|---|---|---|
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini` |
| OpenRouter | `https://openrouter.ai/api/v1` | `anthropic/claude-3.5-sonnet` |
| Groq | `https://api.groq.com/openai/v1` | `llama-3.3-70b-versatile` |
| Ollama (desktop) | `http://10.0.2.2:11434/v1` | `llama3.2` |
| vLLM / gateway | `https://your-host/v1` | your model |

The API key is stored with AES/GCM under a key in the Android Keystore. It is never
logged and never backed up (`android:allowBackup="false"`).

Cleartext HTTP is allowed only for `localhost`, `127.0.0.1` and `10.0.2.2` (emulator
host). For a LAN address, edit `res/xml/network_security_config.xml` — but prefer HTTPS.

---

## Languages

The language catalog lives in `data/Languages.kt`:

| Code | Language | BCP-47 sent to the recognizer |
|---|---|---|
| `en` | English | `en-GB` |
| `fr` | French | `fr-FR` |
| `wo` | Wolof | `wo` |
| `mnk` | Mandinka | `mnk` |
| `ff` | Pulaar | `ff` |
| `dyo` | Jola-Fonyi | `dyo` |
| `snk` | Soninke | `snk` |

The model packs are what make a language truly offline. Android's built-in TTS and
recognizer usually have English and French; Wolof and the other Gambian languages need
your own packs.

---

## Model packs

Packs are JSON manifests plus files, downloaded on demand. See
[docs/MODEL_PACKS.md](docs/MODEL_PACKS.md).

- Catalog: `app/src/main/assets/model_catalog.json`
- Install from a URL at runtime: **Models → Install from URL**
- Files are SHA-256 verified; partial downloads use a `.part` file
- TTS packs use the on-device ONNX VITS runner (`tts/VitsOnnxTtsEngine.kt`)

**Licensing gate:** the app refuses nothing at runtime, but the catalog marks
`commercialUse`. Meta's MMS-TTS Wolof checkpoint is **CC-BY-NC**; do not ship it in a
store build. Use an owned or licensed recording set, or a commercially licensed voice.
The same applies to research ASR checkpoints and their training data.

---

## Device tools and approvals

The model receives OpenAI-style function schemas (`tools/ToolRegistry.kt`).

| Tool | Approval |
|---|---|
| `time_now`, `device_battery`, `location_get` | no |
| `contacts_search`, `calendar_list_events` | no |
| `app_open`, `share_text`, `alarm_set` | no |
| `sms_send`, `phone_call`, `calendar_create_event` | **yes** |

When a write tool runs, `ApprovalManager` pauses the coroutine and shows a modal card
with the tool, a human summary and its arguments. Deny returns a structured
`denied_by_user` result to the model, so it can explain instead of pretending.

Approval is enforced on the device, independently of the model's own judgement.

**SMS and calls degrade gracefully.** If `SEND_SMS` / `CALL_PHONE` is not granted, the
SMS tool opens the messaging app with the text pre-filled and the call tool opens the
dialer; the user still taps send/call. That is also the path to use if Google Play
rejects the restricted permissions.

### Play distribution notes

- `SEND_SMS` and `CALL_PHONE` are restricted on Google Play. The fallback above works
  without them; remove those permissions for a Play build if policy review requires it.
- `READ_CONTACTS`, calendar and location need a prominent disclosure and privacy policy
  before the runtime prompt.
- The app's core function is an assistant, not a default SMS handler, so Play is likely
  to reject direct SMS sending. Sideloading and enterprise distribution do not have that
  restriction.


---

## Project layout

```
app/src/main/java/com/gamchat/app/
  MainActivity.kt, GamChatApplication.kt   Compose host, DI container
  agent/        OpenAI-compatible streaming client, prompt, tool loop
  asr/          platform speech recognizer (pack engine next)
  audio/        16 kHz capture, PCM playback
  data/         languages, conversations, encrypted settings
  models/       pack manifests, catalog, downloader/verifier
  tools/        device tools, registry, approvals
  tts/          platform TTS router, ONNX VITS runner
  ui/           root navigation, chat, voice, models, settings
```

---

## Privacy

- Conversations are stored in the app's private files directory.
- The API key is Keystore-encrypted.
- Tool results are sent to the LLM provider you configure — that is inherent to a cloud
  agent. A future local-model mode will keep them on device.
- No analytics, no ads, no third-party trackers in this build.

---

## Roadmap

1. **M0** — Wolof VITS + Whisper int8 spike: RTF < 0.3, WER measured on real clips.
2. **M1** — On-device ASR engine + pack schema (sherpa-onnx).
3. **M2** — Offline queue: compose turns offline, flush on reconnect.
4. **M3** — Streaming TTS sentence-by-sentence, barge-in.
5. **M4** — MCP server exposing the same tools to any agent; connectors (email, web).
6. **M5** — Cloud computer (CUA) and payments — only after voice quality is proven.

---

## License

Proprietary. All rights reserved. No license is granted for redistribution, store
publication, or commercial use of the GamChat name or code without written permission.
Third-party dependencies keep their own licenses (AndroidX: Apache-2.0, OkHttp:
Apache-2.0, ONNX Runtime: MIT, kotlinx: Apache-2.0).
