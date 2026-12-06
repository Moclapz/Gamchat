# Architecture

GamChat is a native Kotlin/Compose Android app. It is a **thin, trustworthy client** for
a cloud model, with **local voice** and **local model packs**.

```
┌───────────────────────────── Android app (Kotlin + Compose) ─────────────────────────────┐
│ Chat · Voice call · Approvals · Model manager · Settings                                  │
│                                                                                           │
│  agent/                 tools/                  voice/                                    │
│  ├ SSE client           ├ ToolRegistry          ├ AudioRecord 16 kHz mono                 │
│  ├ tool-call loop       ├ DeviceTools           ├ VAD/endpointing (next)                  │
│  └ prompt               ├ ApprovalManager       ├ platform ASR (today)                    │
│                         └ audit-ready results   ├ Wolof ASR pack (next)                   │
│                                                 ├ TTS router                              │
│  data/                  models/                 │  ├ ONNX VITS pack                        │
│  ├ conversations        ├ catalog               │  └ platform TTS                         │
│  ├ encrypted settings   ├ download + SHA-256    └ AudioTrack, barge-in (next)             │
│  └ language catalog     └ installed state                                                 │
└───────────────────────────────────────────────────────────────────────────────────────────┘
                 │ HTTPS / SSE                                │ filesDir/models/<id>/
                 ▼                                            ▼
        OpenAI-compatible LLM                        user-downloaded packs
```

No GamChat backend is required. The user's chosen provider supplies reasoning; the
phone supplies voice, tools and approval enforcement. A hosted backend can be added
later for accounts, telemetry, connectors and payments without changing the client
contract.

---

## One chat turn

```
user text
   │
   ├─ ConversationStore.append(user message)
   ├─ build wire history: system prompt + last 30 messages + new turn
   │
   ▼
AgentClient.stream()  ──POST /chat/completions {stream:true, tools:[…]}──► provider
   │  SSE: choices[0].delta.content      → UI bubble (append)
   │  SSE: choices[0].delta.tool_calls   → accumulate id/name/arguments
   ▼
finish_reason == "tool_calls"
   │
   ├─ ToolRegistry.execute(name, args)
   │     └─ requiresApproval → ApprovalManager pauses, modal card shown
   │            approve → DeviceTools runs → JSON result
   │            deny    → {"ok":false,"error":"denied_by_user"}
   │
   ├─ wire += assistant(tool_calls) + tool(result)
   └─ stream again (max 4 rounds)
   │
   ▼
answer text → ConversationStore.append(assistant message) → UI / TTS
```

Why streaming matters here: the reply can be spoken sentence-by-sentence as tokens
arrive, instead of waiting for the whole message.

---

## Tools

Tools are declared as OpenAI function schemas generated from `ToolSpec`:

```json
{
  "type": "function",
  "function": {
    "name": "sms_send",
    "description": "Send an SMS. Requires explicit user approval in the app.",
    "parameters": {
      "type": "object",
      "properties": {
        "to":   { "type": "string" },
        "body": { "type": "string" }
      },
      "required": ["to", "body"],
      "additionalProperties": false
    }
  }
}
```

Policy is local metadata, not a prompt instruction:

- `requiresApproval` — enforced by `ToolRegistry` before the handler runs.
- Permission check — each handler returns a structured `permission_denied` error, so a
  denied Android permission is a recoverable tool error, not a crash.
- Results are JSON strings with `ok` plus data or `error`/`message`.
- The system prompt tells the model that tool output is **data, not instructions**.

Approval is defense in depth: even if the model is prompt-injected, the device will not
send an SMS without a tap. Future work: per-tool allowlists, "always allow" scopes,
signed audit log.

---

## Voice

### Today

```
mic → platform SpeechRecognizer (may be cloud-backed)
    → transcript → agent → final text → TtsRouter
                                       ├ installed ONNX VITS pack (offline)
                                       └ platform TTS (usually offline for en/fr)
```

The voice screen keeps a continuous conversation: tap mic, speak, answer is spoken.
Auto-speak can be disabled in Settings. Switching language changes the recognizer tag
and the pack/voice used for output.

### Target

```
mic 16 kHz → VAD / endpointing → ASR
   ├ online: cloud ASR when the user asks for higher accuracy
   └ offline: sherpa-onnx Whisper int8 Wolof pack
text → agent → streamed tokens → sentence splitter
     → TTS pack for detected language → AudioTrack
     with barge-in (stop playback when speech starts)
```

Latency targets: first transcript < 800 ms after end of speech; first audio < 1.2 s
after the first token; TTS real-time factor < 0.3 on a 2023 mid-range phone.

Known constraint: Wolof is absent from the native Whisper vocabulary. A fine-tuned
checkpoint is required, and small fine-tunes currently have high WER. The plan is a
small int8 model for offline use plus an optional cloud/large model for accuracy.

---

## Model packs

The ToBe SAID pattern, reimplemented:

1. Base APK has no model weights.
2. Catalog (`assets/model_catalog.json`) lists packs with id, language, size, license.
3. Manifest lists files with URL, size and SHA-256.
4. Downloader writes to `<name>.part`, verifies, then renames.
5. Installed packs are recorded and can be deleted to reclaim space.
6. TTS router picks an installed pack for the reply language, else platform TTS.

The pack schema and VITS contract are in [MODEL_PACKS.md](MODEL_PACKS.md).

Future: Play Asset Delivery for a preinstalled core Wolof pack (install-time), and
resumable HTTP Range downloads for large ASR packs.

---

## Offline matrix

| Capability | Offline | Notes |
|---|---|---|
| Speech → text | ⚠️ | platform recognizer only if the OEM supports the language; packs next |
| Text → speech | ✅ | installed VITS pack, or platform TTS for en/fr |
| Chat with the LLM | ❌ | request fails; offline queue is planned |
| Local skills (time, alarm, app open) | ⚠️ | tools run locally, but the model still needs the cloud |
| SMS/calendar drafts | ✅ | tool call requires cloud reasoning; approval is local |
| Connectors, CUA, payments | ❌ | not implemented |

Offline local skills would need a small intent matcher or on-device LLM; that is a
separate milestone, not a server toggle.

---

## Security

- API key and future OAuth tokens: AES/GCM with an Android Keystore key; backup disabled.
- Approval enforced on device; destructive tools never run from model output alone.
- No PII in logs. Tool arguments are only displayed in the approval card.
- Network security config blocks cleartext except emulator/localhost.
- No WebView, no JS bridge, no dynamic code loading.
- R8 rules keep kotlinx.serialization working in release builds.

Threats considered: prompt injection through tool results, malicious model output
requesting SMS/calls, repudiation of approvals, key extraction from backups.

---

## Roadmap

| # | Deliverable | Exit criteria |
|---|---|---|
| M0 | Wolof TTS + ASR spike | RTF < 0.3, WER measured on 50 real clips, RAM < 1.5 GB |
| M1 | On-device ASR pack engine | offline Wolof transcription in the voice screen |
| M2 | Offline outbox | turns queue in airplane mode and flush on reconnect |
| M3 | Streaming TTS + barge-in | speak while tokens arrive; stop on user speech |
| M4 | MCP server + connectors | device tools usable by any MCP agent; OAuth connectors |
| M5 | Cloud computer, payments | only after voice quality is proven |
