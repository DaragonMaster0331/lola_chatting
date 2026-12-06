# LolaSpeak — offline English conversation tutor (Android)

LolaSpeak is a chat partner for practising English that runs **entirely on the phone**: no
language model, no server, no account. It holds topic conversations, asks follow-up questions
about what the learner said, gently corrects grammar, introduces vocabulary with spaced
repetition, and remembers things between sessions ("Last time you told me you like tennis…").

It is a hybrid system: a dialogue state machine and rule-based NLU, sentence embeddings from
all-MiniLM-L6-v2 (int8, ONNX Runtime) for understanding paraphrases, a content-driven question
bank and template realiser, a grammar checker (rules plus an on-device T5-small grammar
correction model, Unbabel/gec-t5_small int8), long-term memory and an SM-2 vocabulary
scheduler. Every response is generated from authored content, so nothing the tutor says is
invented by a model.

## Features

- 6 CEFR levels (A1–C2) and 20 topics, ~340 bank questions in 64 scenarios, 756 templates, 771 intent examples.
- Context-aware replies: reactions fit what the learner said (food, sport, jobs, places, pets,
  illnesses, achievements, "no" answers, their own adjectives: "It was amazing" → "It sounds amazing!"),
  and answers about other people ("My mother is a teacher") get questions about that person.
- Entity-driven follow-ups: 450 entities in 38 categories ("I play badminton" → "Who do you
  usually play badminton with?"), tense-aware and level-filtered.
- Grammar correction (30 rules, ~40 patterns + token rules) shown as *better / more natural / why*.
- Vocabulary: 480 words (every topic × level), highlights in the chat, review with SM-2.
- Memory across sessions; daily variation (different openings and questions each day).
- Speech input (on-device recognizer preferred) and text-to-speech for Lola's messages.
- 9 screens: Welcome, Level, Topics, Conversation, Grammar, Vocabulary, Progress, History, Settings.

## Project layout

| Path | What |
|---|---|
| `engine/` | Pure Kotlin/JVM conversation engine (NLU, dialogue, generation, grammar, memory, vocabulary). No Android dependencies; fully unit-tested. |
| `app/` | Android app: Room + DataStore data layer, Hilt, repositories/use cases, MVVM UI with XML views. |
| `app/src/main/assets/content/` | All educational content (JSON). The engine never hard-codes conversation content. |
| `app/src/main/assets/models/` | `minilm_l6_v2_qint8.onnx` (22 MB) + `vocab.txt`; optional `static_embeddings.lse`. |
| `tools/` | Content authoring and validation scripts (Python, not shipped). |
| `docs/` | [Architecture](docs/ARCHITECTURE.md), [content authoring](docs/CONTENT.md), [performance & evaluation](docs/PERFORMANCE.md). |

## Building

Requirements: JDK 17+ (21 used), Android SDK with `platforms;android-37.0` and build-tools 36+,
`local.properties` with `sdk.dir=…`. Gradle 9.1 via the wrapper.

```bash
./gradlew :engine:test              # 72 engine tests incl. the 100-session evaluation and chat-quality checks
./gradlew :app:testDebugUnitTest    # Robolectric: data-layer journey + UI smoke test of all screens
./gradlew :app:assembleDebug        # per-ABI + universal debug APKs in app/build/outputs/apk/debug/
./gradlew :app:lintDebug            # Android lint
./gradlew :engine:precomputeEmbeddings   # optional: ship vectors for all static texts
python tools/check_content.py       # validate all content after editing it
```

On Windows, the JVM build of ONNX Runtime needs the Visual C++ 2015–2022 x64 redistributable
(`msvcp140_1.dll`). Without it the ONNX tests are skipped and `precomputeEmbeddings` cannot run;
everything else works. The Android app is unaffected (ONNX Runtime Android bundles its runtime).

## Status

- Engine, content, tests and the app build are complete; lint passes.
- The app runs under Robolectric (JVM Android): a full learner journey through the data layer
  and a UI smoke test that goes through onboarding, a conversation turn with a correction and
  all screens. It has **not yet been run on a real device or emulator** (the development VM has
  no hardware virtualization). Under Robolectric ONNX Runtime Android cannot load, so those tests
  exercise the lexical fallback; the semantic model path needs a phone. See
  [docs/PERFORMANCE.md](docs/PERFORMANCE.md#on-device-measurement) for on-device measurement.
- Release signing: copy `keystore.properties.example` to `keystore.properties` (git-ignored)
  and point it at your keystore; without it release builds use the debug key.

## Third-party models

- all-MiniLM-L6-v2 (sentence-transformers), Apache-2.0 — `assets/models/minilm_l6_v2_qint8.onnx`.
- Unbabel/gec-t5_small, Apache-2.0 — grammar correction; int8 ONNX export from
  JonaWhisper/jonawhisper-gec-t5-small-onnx — `assets/models/gec_t5_small_*`, `gec_spiece.tsv`.
