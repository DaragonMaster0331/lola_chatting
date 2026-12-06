# Architecture

## Modules

```mermaid
flowchart LR
    subgraph app [":app (Android)"]
        UI["UI: 9 Fragments + ViewModels (MVVM, XML views)"]
        UC["Domain: use cases"]
        REPO["Repositories"]
        DB[("Room (18 tables)")]
        DS[("DataStore settings")]
        EP["EngineProvider: content + ONNX encoder"]
    end
    subgraph engine [":engine (pure Kotlin/JVM)"]
        CE["ConversationEngine"]
    end
    ASSETS[/"assets: content/*.json, models/*.onnx"/]
    UI --> UC --> REPO
    REPO --> DB
    REPO --> DS
    REPO --> EP --> CE
    EP --> ASSETS
```

- **`:engine`** has no Android dependency. It is a pure function per turn:
  `respond(previousState, learnerText, learnerContext) → TurnResult(newState, message, correction, memories, …)`.
  The app persists `SessionState` (JSON) after every turn, so a conversation resumes exactly
  where it stopped, and the engine is deterministic for tests.
- **`:app`** follows Clean Architecture + MVVM: Fragments observe ViewModels (StateFlow), which
  call use cases (`domain/UseCases.kt`), which use repositories (`data/repository`). Hilt wires
  it together (`di/AppModule.kt`).

## Engine pipeline (one learner turn)

```mermaid
flowchart TD
    IN["Learner text"] --> N["Normalize: contractions, misspellings"]
    N --> R["Rule-based dialog act<br/>(greeting, clarify, don't know, ask back, change topic, …)"]
    R -->|STATEMENT and ≤12 words| S["Semantic act match<br/>(MiniLM embeddings vs act.* examples)"]
    R --> E["Entities: gazetteer over lemmas<br/>(longest match, negation)"]
    S --> A["Answer intent (ans.*), topic-scoped<br/>→ routing key int:… + implied entity"]
    E --> T["Sentiment · yes/no · tense · option match"]
    A --> T
    T --> G["Grammar check → correction card"]
    T --> M["Memory extraction (interest, experience, plan, facts)"]
    T --> D["Dialogue state machine"]
    D --> P["Plan: scripted next question (n-keys) · entity follow-up ·<br/>opinion/comparison · memory reference · vocabulary · wrap-up"]
    P --> TPL["Template realisation with grammatical slots<br/>(a/an, plurals, verb forms) + novelty-aware selection"]
    TPL --> OUT["TurnResult"]
```

Key engine packages (`engine/src/main/kotlin/com/lolaspeak/engine/`):

| Package | Responsibility |
|---|---|
| `nlp` | Lexicon, tokenizer/normalizer, morphology (inflection + lemmas), POS tagger, sentiment, entity extractor |
| `embeddings` | WordPiece tokenizer, ONNX MiniLM encoder (mean pooling + L2), lexical fallback encoder, vector caches, int8 static vector file |
| `semantic`, `intent` | Nearest-neighbour label index; NLU pipeline combining rules and embeddings |
| `grammar` | Data-driven regex patterns, token rules (agreement, tense, articles, …), a/an agreement |
| `dialogue`, `conversation` | Serializable session state, stages, the `ConversationEngine` |
| `generation` | Template engine + slot builder, question planner, entity follow-up planner |
| `memory`, `vocabulary` | Long-term memory selection; SM-2 scheduling, vocabulary coach (find/introduce/highlight) |

**Understanding is layered.** Rules decide first (high precision). Embeddings fill in
paraphrases only when rules found nothing, and only above per-encoder thresholds with a margin
over the runner-up. If the ONNX model cannot load, the app falls back to a lexical encoder and
the tutor still works.

**Determinism and daily variation.** Every random choice uses
`Hashing.combine(seed, turn, botTurn, purpose)`. The session seed is derived from the
installation seed, the epoch day, the selected topics and the session index of the day, so the
same inputs give the same conversation while different days differ. Question and scenario history
from earlier sessions lower the weight of recently used content.

## App data layer

Room tables (`app/.../data/db/Entities.kt`):

- Learner data: `user_profile`, `conversation` (with serialized engine state), `chat_message`
  (correction / highlights / suggestions as JSON), `conversation_memory`, `vocabulary` (catalog +
  SRS state), `grammar_mistake`, `learning_progress` (per day), `daily_scenario`,
  `question_history`, `user_learning_statistics`.
- Content (seeded from assets by `ContentSeeder`, re-seeded when the content signature changes):
  `topic`, `sub_topic`, `sentence_template`, `intent`, `intent_example`, `grammar_rule`,
  `grammar_error_pattern`, `content_meta`.

`ConversationRepository.send()` builds a fresh `LearnerContext` from the database, runs the engine
on `Dispatchers.Default` and writes everything the turn produced in one transaction.

`EngineProvider` loads the content bundle, copies the model out of the APK once (it is stored
uncompressed, `noCompress += "onnx"`), creates the ONNX session and the vector cache: shipped
`static_embeddings.lse` if present, otherwise vectors computed on first launch are saved to
`files/models/embeddings_cache.lse` so later launches are fast.

## UI

Single activity, Navigation component, bottom navigation (Chat, Words, Grammar, Progress,
History) and Settings in the toolbar. Onboarding (Welcome → Level) runs once. The conversation
screen shows Lola's messages with highlighted vocabulary, a correction card under corrected
learner messages, suggestion chips, speech input and text-to-speech.
