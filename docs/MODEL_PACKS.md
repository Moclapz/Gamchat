# Model packs

GamChat keeps the APK small. Language capability comes from **model packs** that the
user downloads once. A pack is a JSON manifest plus one or more files.

Packs live under `filesDir/models/<pack-id>/`. Installed state is recorded in
`filesDir/models/installed.json`.

---

## Manifest

```json
{
  "id": "wo-tts-vits",
  "name": "Wolof voice",
  "type": "tts",
  "language": "wo",
  "version": 1,
  "engine": "onnx-vits",
  "sampleRate": 16000,
  "license": "Proprietary — GamChat voice license",
  "commercialUse": true,
  "downloadSizeMb": 58,
  "minRamMb": 900,
  "description": "On-device Wolof voice.",
  "available": true,
  "files": [
    {
      "path": "model.onnx",
      "url": "https://cdn.example.com/wo-tts-vits/model.onnx",
      "sha256": "9f2c…",
      "bytes": 58000000
    },
    {
      "path": "vocab.json",
      "url": "https://cdn.example.com/wo-tts-vits/vocab.json",
      "sha256": "1ab3…",
      "bytes": 1204
    },
    {
      "path": "config.json",
      "url": "https://cdn.example.com/wo-tts-vits/config.json",
      "sha256": "77d0…",
      "bytes": 96
    }
  ]
}
```

Fields:

| Field | Meaning |
|---|---|
| `id` | Stable pack id; also the install directory name |
| `type` | `tts` or `asr` |
| `language` | Matches a code in `data/Languages.kt` |
| `engine` | `onnx-vits` for TTS today; ASR engines reserved |
| `license` | Human-readable license string shown to the user |
| `commercialUse` | `false` means the pack must not ship in a store build |
| `available` | `false` hides install behind a "not published" state |
| `files[].path` | Relative path inside the pack directory |
| `files[].sha256` | Lowercase hex; verified before the file is moved into place |
| `files[].bytes` | Expected size; used for the progress bar |

The app refuses to install a pack with no files, a file with no URL, or a file whose
checksum does not match. `available`/`commercialUse` are policy metadata; the download
code does not silently override them.

---

## Catalog

`app/src/main/assets/model_catalog.json` is the built-in catalog:

```json
{
  "version": 1,
  "packs": [ { "id": "wo-tts-vits", "...": "..." } ]
}
```

Unknown fields (for example `notes`, `updated`) are ignored, so you can annotate the
file freely. Add a pack by adding an object to `packs`.

You can also install any manifest at runtime: **Models → Install from URL**. The
manifest itself is fetched with HTTPS, then each file is downloaded and verified.

---

## TTS pack contract (`engine: "onnx-vits"`)

The current runner is `tts/VitsOnnxTtsEngine.kt`. Expected files:

```
model.onnx     VITS exported to ONNX
vocab.json     { "<pad>": 0, "<unk>": 1, "a": 5, ... }
config.json    { "sampling_rate": 16000 }   (optional)
```

Model interface:

- Input `input_ids`: `int64[1, T]`
- Optional input `attention_mask`: `int64[1, T]` (passed only if the model declares it)
- Output: `float32` waveform shaped `[1, 1, T]`, `[1, T]` or `[T]`

Text handling is deliberately minimal:

1. lowercase the text,
2. map each Unicode character through `vocab.json`,
3. map unknown characters to `<unk>`.

This matches simple character-based VITS exports and MMS-style vocabularies, including
Wolof letters such as `ŋ`, `ñ` and `ë` — **make sure they are in `vocab.json`**. A
production voice should add a proper text cleaner/phonemizer before the tokenizer.

`sampleRate` in the manifest is informational; the runner reads `config.json` when
present and otherwise assumes 16 kHz.

---

## ASR packs (planned)

ASR packs will use the same manifest with `"type": "asr"` and an engine such as
`sherpa-onnx-whisper`. Planned files: encoder/decoder ONNX, tokenizer, and a language
config. `audio/AudioRecorder.kt` already produces 16 kHz mono PCM, and
`asr/PlatformAsrEngine.kt` defines the callback shape the pack engine will implement.

Until then, voice input uses the platform recognizer. Wolof is usually unavailable
there, which is exactly why the packs exist.

---

## Licensing

Three separate rights matter:

1. **Model weights** — e.g. Meta MMS-TTS is CC-BY-NC; it cannot be used commercially.
2. **Training data** — a permissive checkpoint can still carry a restricted dataset.
3. **Voice likeness** — a cloned speaker needs consent for commercial use.

Only set `commercialUse: true` when all three are cleared. Keep the license string
specific (license name + source) so a release review can verify it.

The catalog shipped here intentionally marks its placeholder packs `false` and gives
them no files.
