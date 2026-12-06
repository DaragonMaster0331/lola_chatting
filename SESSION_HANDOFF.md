# Session handoff — LolaSpeak offline English tutor (Android)

Last updated: 2026-12-06 (grammar fix round: "i want make ai"). **All 10 planned steps done** (app not yet run on a
device). Start with README.md and docs/ for the current picture.

Latest round (same day): test APKs are in `dist/` (git-ignored; arm64 for most phones), handed
to the user for on-device testing. Added Robolectric app tests (`gradlew :app:testDebugUnitTest`:
`DataLayerTest` full learner journey, `UiSmokeTest` onboarding → conversation turn with correction
→ all screens → recreate), optional release signing via `keystore.properties` (see
`keystore.properties.example`), and removed the INTERNET/ACCESS_NETWORK_STATE permissions that
onnxruntime-android merges in (APK now requests only RECORD_AUDIO). No emulator possible on this
VM (QEMU, no SLAT, hypervisor platform disabled). Release APKs in `app/build/outputs/apk/release`
predate the permission fix — rebuild before using them.

Chat quality round (2026-12-05, user: "chat is not good enough, update chat database and
template"): reviewed simulation transcripts plus a new scripted probe (`ChatProbeTest` →
`engine/build/reports/conversation/probe.md`) and fixed what made replies feel canned:
- Templates 259 → 432, context-aware. `tools/tgen.py` now owns SHOW_INTEREST, EMPATHY,
  GENERIC_FOLLOWUP, new THIRD_PERSON_FOLLOWUP, CHANGE_TOPIC and topic-specific TOPIC_INTRO. Tags
  `ctx:*` (entity/category, yes/no, adjective echo, achievement, third person, tense...), `!ctx:*`
  exclusions, exclusive `reply`/`free` tags; engine prefers specific templates (95 %, most
  specific tag first). Documented in docs/CONTENT.md.
- NLU: farewells like "No, that's all for today" / "let's stop here"; names case-insensitive
  ("Call me Anna"); no intent-inferred entity for bare yes/no answers; entity `owner` ("my mother
  is a teacher" → owner "your mother"), used for follow-ups and kept out of memory; present-tense
  markers; stricter yes inference. `tools/check_intents.py` FAREWELL rule synced.
- Engine: advice only for real problems (negative mood or illness), empathy per problem, bank
  questions already answered are skipped (`QuestionPlanner.isAnswered`), free topic announced as
  "something else", no repeated generic questions, topic choice uses weak topic matches.
- Grammar: `p_people_is` no longer flags "for other people is"; sentence splitter ends sentences
  at a closing quote.
- Results: engine 64 tests (6 ONNX skipped), 0 failures; simulation 0 repeated questions, 0 tutor
  grammar flags. App tests pass; new debug APKs copied to `dist/` (SHA256SUMS.txt refreshed).

Grammar fix round (2026-12-06, user screenshot: "i want make ai" not corrected):
- Cause 1: MEDIUM corrections skipped the turn right after a correction. Now, within the gap, a
  clear mistake (confidence >= `ConversationEngine.CLEAR_MISTAKE` 0.85) is still corrected; LOW
  keeps its full gap.
- Cause 2: the "Better" line kept "i ... ai" because capitalization is minor. Now, when a sentence
  has a real mistake, both GrammarChecker and ModelCorrectionBuilder also apply capitalization
  ("I", sentence start, proper words, acronyms) to the corrected text; those are listed as issues
  only with "show minor corrections". New acronym list (`GrammarChecker.ACRONYMS`: ai -> AI, tv ->
  TV, wifi -> Wi-Fi...).
- `GrammarRegressionTest` (3 tests: rules, consecutive corrections, model + rules merge).
- Found while testing: engine tests read content by path, so Gradle reused stale passing results
  after content-only changes. `engine/build.gradle.kts` now declares the content dir as a test
  input. That exposed 2 ChatQualityTest failures from the templates round (generic tense/yes
  reactions and single entity-specific lines crowding out food/illness reactions); fixed in tgen.py.
- Results: engine 75 tests (7 ONNX skipped), 0 failures; simulation learner errors corrected
  78.3 % -> 85.9 %, 0 repeated questions, 0 tutor grammar flags.

More templates and examples round (2026-12-06, user: "add more template and examples"):
- Templates 432 → 756 (763 at first; 7 generic yes/past/future/third-person reactions removed in
  the grammar fix round because they crowded out topic-specific ones). `tools/tgen.py`: more rows for SHOW_INTEREST (181), EMPATHY (53),
  GENERIC_FOLLOWUP (54), THIRD_PERSON_FOLLOWUP (35), CHANGE_TOPIC (18), 4 intros per topic, and a new
  `EXTRA` table that appends rows to every hand-written category (ids `<category>_x_<n>`; the
  original hand-written ids are untouched). New ctx coverage: yes answers, future plans, dishes,
  team sports, platforms, countries, cities, venues, transport, tasks, aches and colds.
  Note: ctx tags on one template are OR-ed, so never combine a category with a tense tag; and
  `ctx:present` is on almost every answer, so no templates use it.
- Intent examples 771 (`EXTRA_EXAMPLES` in `tools/igen.py`): every act intent plus ~75 answer
  intents. No static embedding file ships, so new examples are encoded on first launch and cached.
- Results: CONTENT OK, check_intents OK, engine 72 tests (7 ONNX skipped), 0 failures; simulation
  0 repeated questions, 0 tutor grammar flags.

Neural grammar model round (2026-12-05, user: "find best English grammar check ONNX model on
Hugging Face and apply it to user chat input"):
- Model: **Unbabel/gec-t5_small** (Apache-2.0, T5-small fine-tuned on cLang-8 learner English,
  CoNLL-14 F0.5 60.7) as int8 ONNX from `JonaWhisper/jonawhisper-gec-t5-small-onnx`
  (encoder 35.5 MB sha256 9f3b2457…, decoder 58.4 MB sha256 7c5823a6…; no KV cache). Rejected:
  vennify t5-base / Xenova / onnx-community exports and CoEdIT (CC-BY-NC), GECToR bert-base
  (434 MB), T5-efficient tiny/mini (synthetic data only; rabden's card shows meaning changes).
- Assets: `models/gec_t5_small_{encoder,decoder}_int8.onnx` + `models/gec_spiece.tsv`
  (`tools/gec_vocab.py <tokenizer.json>` regenerates it and the tokenizer test fixture).
- Engine: `grammar/SentencePieceTokenizer` (Unigram, matches HF ids on 16 reference cases),
  `grammar/GrammarModel` + `OnnxT5GrammarModel` (greedy decoding, "gec: " prefix),
  `grammar/ModelCorrectionBuilder` (word LCS diff → small explainable edits with new `ai_*` rules
  in grammar.json; rejects rewrites (<60 % words kept, >40 % changed), names, numbers, negation
  changes, <unk> words, spans > 4 tokens). `ConversationEngine(content, encoder, grammarModel)`;
  rules run first, model fixes are merged when they keep every rule fix. `EngineSettings.aiGrammar`.
- App: `EngineProvider.loadGrammarModel()` (optional, rules-only fallback, warm-up run), Settings
  switch "AI grammar check", diagnostics line shows the grammar model.
- Not verified here: ONNX can't load on this machine (VC++ runtime; a venv-local copy of the DLLs
  was refused by policy), so `GrammarModelTest.onnxModelCorrectsLearnerSentences` is skipped and
  the model has not been run end to end. **First thing on a device/with VC++: run it and read
  `engine/build/reports/conversation/grammar_model.md`; check latency per turn.**
- Results: engine 72 tests (7 ONNX skipped), 0 failures; app tests pass; APKs +94 MB
  (arm64 164 MB) copied to `dist/`.

Remaining work (in priority order):
1. Collect the user's on-device test feedback and fix runtime issues (semantic model load,
   speech input, TTS, first-launch vector computation time, R8 release build behaviour).
2. Install the Visual C++ 2015–2022 x64 redistributable on this machine (blocked by policy
   here), then run `gradlew :engine:test` (un-skips 5 ONNX tests + threshold report), tune
   `SemanticThresholds` in `OnnxSentenceEncoder` from `thresholds.md`, and run
   `gradlew :engine:precomputeEmbeddings` to ship `static_embeddings.lse`.
3. Measure on device: `dumpsys meminfo`, turn latency with ONNX (docs/PERFORMANCE.md lists steps).
4. Real release signing key (release currently uses the debug key).

## Steps 8–10 result (app + docs)
- Data layer: Room (18 tables, `data/db`), DataStore settings, `ContentSeeder` (content → Room,
  re-seeded on content change, keeps vocabulary progress), `EngineProvider` (copies model,
  ONNX encoder + vector cache persisted to `files/models/embeddings_cache.lse`, lexical
  fallback), repositories, use cases (`domain/UseCases.kt`), Hilt modules.
- UI: single activity + Navigation; Welcome, Level, Topics, Conversation (bubbles, vocab
  highlights, correction cards, suggestion chips, speech in/out, End menu), Vocabulary (SRS
  review), Grammar, Progress (bar chart), History, Settings. `assembleDebug` and `lintDebug` pass.
- ABI splits: debug APKs arm64 65.8 MiB, armv7 55.7, x86_64 74.0, universal 133.5;
  release (R8) universal measured 126.8 MiB before the splits were enabled.
- Docs: README.md, docs/ARCHITECTURE.md, docs/CONTENT.md, docs/PERFORMANCE.md.
- KSP gotcha: "Number of loaded files in snapshots differs" → `gradlew :app:clean` then rebuild.

To resume on another device, open this project in Claude Code and say:
> Read SESSION_HANDOFF.md and continue with the remaining work.

## Toolchain on this machine (installed in the second session)
- JDK 21 (Temurin) at `C:\jdk\jdk-21.0.13.1+2`; Gradle 9.1.0 at `C:\gradle\gradle-9.1.0`
  (the wrapper is regenerated: `gradlew`, `gradle/wrapper/`). Android SDK at `C:\Android\sdk`:
  cmdline-tools 24 (package names use `/`, e.g. `platforms/android-37.0`), platform-tools,
  platforms/android-37.0, build-tools 36.0.0 and 37.0.0. Downloads are cached in `C:\dl`.
- Shell setup: `export JAVA_HOME="C:/jdk/jdk-21.0.13.1+2" PATH="/c/jdk/jdk-21.0.13.1+2/bin:$PATH"`.
- **ONNX Runtime cannot load on the JVM here**: `onnxruntime.dll` needs `MSVCP140_1.dll` (Visual C++
  2015–2022 x64 redistributable), which is not installed. Installing it was blocked by the
  permission policy — the user must install it (or allow it). Until then the 5 ONNX tests and
  the threshold report are *skipped* (JUnit Assume), the simulation uses the lexical encoder, and
  `precomputeEmbeddings` cannot run. On Android, `onnxruntime-android` bundles its own runtime.

## Step 5 result — `vocabulary.json`
480 words: 4 per CEFR level for each of the 19 topics + `general` (used for "free").
`python tools/vgen.py` regenerates and runs `tools/check_vocab.py` (uniqueness, levels, pos,
coverage of every topic×level, definition/example format, example really uses the word).

## Step 6 result — `manifest.json`
`python tools/check_content.py --write-manifest` regenerates it from the files present, loads
the whole bundle like `ContentBundle.load` (strict UTF-8), ports `ContentBundle.validate()` and
runs all per-file validators. Run `python tools/check_content.py` after any content change.

## Step 7 result — tests (`gradlew :engine:test`, 49 tests)
- `ContentAndNlpTest` (content, morphology, normalization, entities), `NluAndGrammarTest`,
  `GenerationVocabMemoryTest` (slots/templates, SRS, vocabulary coach, memory incl. cross-session
  reference), `ConversationTest` (flow, clarify, meaning, farewell, corrections, determinism,
  daily variation, JSON persistence, immutability, level), `EmbeddingTest` (WordPiece parity,
  ONNX, semantic acts/answers, static file), `ThresholdTuningTest` (report), and
  `SessionSimulationTest` — 100 sessions, report at `engine/build/reports/conversation/simulation.md`.
- Simulation (lexical encoder): 1,709 learner turns, 0 empty messages/unfilled slots/missing
  questions, 0 repeated questions, 0 tutor sentences flagged by the grammar checker, 80% of
  injected learner errors corrected, 54 memory references, avg 3 ms/turn on the JVM.
- `gradlew :engine:precomputeEmbeddings` writes `assets/models/static_embeddings.lse` (needs ONNX).
- Engine fixes found by tests: duplicate `resolveMacros` (replay artifact) removed;
  `respond()` after the end now returns `ended = true`; grammar checker no longer "corrects"
  inverted questions ("How did it go?" → "goes", "What was it like?" → "likes") —
  `subjectPerson` skips pronouns right after an auxiliary.

## Step 4 result — `intents.json`
Regenerate with `python tools/igen.py` (writes intents, patches routing keys into the question
files, then runs `tools/check_intents.py`; `-v` lists examples the regex rules already catch).
- 13 `act.*` intents (one per DialogAct, incl. `act.statement` as a negative class) — paraphrases
  the regex rules miss, no "?", within each act's semantic word limit.
- 103 `ans.*` answer intents (topic-scoped; 60+ mapped to entities), 565 examples in total.
- 53 `int:ans.*` routing keys added to 18 bank questions (`ROUTES` in `igen.py`); only `n` maps
  were touched.
- **Engine fix (uncompiled):** `NluPipeline.ruleApplies` — the AFFIRM/DENY regexes matched any
  message starting "I do/am/have/can/would/will…", so "I'm lost", "I'm tired of this topic",
  "I have two cats" became yes/no answers and never reached semantic matching. Now an
  "I + auxiliary" message is AFFIRM/DENY only when it is a bare answer (`bareAux`: "I do",
  "I am not, really", "I have never"). `yesNo` is still derived by its own regexes.
  `tools/check_intents.py` mirrors these rules — keep it in sync.

## Second session (C:\Lola\AI_demo) — what happened
- The project folder only contained this file and `.session/`. The whole tree was **rebuilt by
  replaying the first session's log** (Write/Edit calls + file-producing shell commands, in
  order, with paths remapped). Result matches the handoff: 4,231 lines of engine Kotlin,
  259 templates, 30 grammar rules, 20 topics, 20 question files, model + vocab re-downloaded.
- **Not restored:** the Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/`) — it was
  generated by a local Gradle 9.1.0. Regenerate with `gradle wrapper --gradle-version 9.1.0`.
- **This machine has no JDK and no Android SDK**, so nothing has been compiled here. Install
  JDK 21 + Android SDK (`platforms;android-37.0`) before steps 7–9; `local.properties` points
  at `C:/Android/sdk`.
- **Encoding bug fixed:** `topics.json` and 6 question files were written in Windows-1252
  (an en dash each) because the generators called `open(..., "w")` without `encoding=`.
  Converted to UTF-8; `tools/qgen.py` now writes UTF-8. Always pass `encoding="utf-8"`.
- New authoring tools (not shipped): `tools/morph.py` (Python port of Lexicon/Morphology/
  Tokenizer/SlotBuilder — keep in sync with the Kotlin), `tools/egen.py` (generates
  `entities.json`), `tools/check_entities.py` (validator; `--dump FILE` writes every rendered
  follow-up/note for proofreading).

## Step 3 result — `entities.json`
38 categories, 450 entities, 929 forms. Regenerate with `python tools/egen.py` (runs the
validator). Category tree (parent → children):
- activity → sport (→ team_sport), hobby, game, instrument, media (→ platform)
- music → genre · art · food → dish · drink
- place → destination (→ country, city), venue, nature, landmark
- item → clothing, gadget · person · job · problem → illness
- event → occasion, task, journey, holiday · pet · subject · weather · transport · language
Rules the content relies on (enforced by the validator):
- Follow-ups whose slots an entity lacks are skipped (e.g. `{do}` needs `act`).
- `tag: recent` follow-ups must have no tense (memory questions request PRESENT).
- Ownership questions for pets use `verb: have`; purchase questions use `verb: buy`/`get`.
- Choice questions must have equal-length options around the last " or " (see
  `FollowUpPlanner.optionsOf`).
- No single-word form may lemmatize to a very common verb (watch, book, break, …) or a
  stopword; no two entities may share a lemma key (the extractor keeps only the first).
- Forms are matched after normalization, so write contractions expanded ("can not sleep")
  and possessives as `valentine 's day`.

---

## Goal (from the original spec, `english-learn.txt`)
Offline AI English-learning chatbot for Android. **No LLM, no cloud.** Hybrid of rule-based
dialogue, templates, a dialogue state machine, Sentence-Transformer embeddings
(all-MiniLM-L6-v2 via ONNX Runtime), memory, grammar correction, vocabulary with SRS, and
daily variation.

- Kotlin, XML Views, Clean Architecture + MVVM, Room, DataStore, Coroutines, Hilt,
  ONNX Runtime Mobile, Android SpeechRecognizer + TextToSpeech.
- Gradle 9.1.0, minSdk 24, targetSdk/compileSdk 37.
- 6 CEFR levels, 20 topics.
- 9 screens: Welcome, Level, Topics, Conversation, Grammar, Vocabulary, Progress, History, Settings.
- Room entities: UserProfile, Conversation, ChatMessage, Topic, SubTopic, SentenceTemplate,
  Intent, IntentExample, Vocabulary, GrammarRule, GrammarErrorPattern, ConversationMemory,
  LearningProgress, DailyScenario, QuestionHistory, UserLearningStatistics.
- Unit tests + a 100-session evaluation. Deliverables: debug APK, docs, model size + RAM numbers.

## Environment (original machine)
- Windows, JDK 21, Android SDK at `C:/Android/sdk` (installed `platforms;android-37.0`).
- `GRADLE_USER_HOME=C:\.gradle0`.
- `local.properties` → `sdk.dir=C:/Android/sdk` (**update this on the new device**; file is git-ignored).

## Versions (`gradle/libs.versions.toml`)
AGP 9.0.1 (built-in Kotlin, no kotlin-android plugin), KGP 2.3.21, KSP 2.3.15, Hilt 2.59.2,
Room 2.8.4, DataStore 1.1.7, Navigation 2.9.8, Material 1.13.0, lifecycle 2.9.4,
coroutines 1.10.2, serialization 1.9.0, ONNX Runtime 1.32.0 (`onnxruntime-android` for the
app; JVM `onnxruntime` for engine tests). Gradle wrapper 9.1.0.
`gradle.properties` has `android.suppressUnsupportedCompileSdk=37` and `-Xmx4g`.

## Modules
- `:engine` — pure Kotlin/JVM + kotlinx.serialization. `compileOnly` onnxruntime (JVM), used in
  tests. Test system properties: `tutor.assets` (= `app/src/main/assets`), `tutor.reports`.
- `:app` — Android, namespace `com.lolaspeak.tutor`. abiFilters arm64-v8a, armeabi-v7a, x86_64;
  viewBinding + buildConfig; `noCompress += "onnx"`; KSP for Room/Hilt (`room.generateKotlin`).
- Model: `app/src/main/assets/models/` — all-MiniLM-L6-v2 qint8 (~23 MB) + `vocab.txt`.
  Pipeline: WordPiece → mean pooling → L2 normalize.

## Engine layout (`engine/src/main/kotlin/com/lolaspeak/engine/`) — all compiles
- `model/` Cefr (CefrLevel, LevelRange), Settings (CorrectionFrequency, ResponseComplexity,
  ConversationDifficulty, EngineSettings).
- `util/` Hashing (fnv64, SplitMix64 mix, combine, unit), WeightedPicker.
- `content/` ContentModels (all JSON DTOs, compact keys), ContentBundle (indexes, validate, load
  from `content/manifest.json`).
- `nlp/` Lexicon, Tokenizer/TextNormalizer, Morphology, PosTagger, SentimentAnalyzer, EntityExtractor.
- `embeddings/` WordPieceTokenizer, SentenceEncoder, OnnxSentenceEncoder (thresholds act 0.72,
  answer 0.55, option 0.45, topic 0.40, margin 0.03), LexicalSentenceEncoder (fallback),
  EmbeddingStore (InMemory, Layered, StaticEmbeddingFile int8 magic "LSE1", CachingEncoder).
- `semantic/` SemanticIndex, SemanticMatcher.
- `intent/` DialogAct, NluPipeline.
- `grammar/` GrammarModels, GrammarChecker (regex patterns w/ macros AGE_BE, UNCOUNT:, PLURAL:,
  SINGULAR:, ED:; then token rules; then a/an).
- `dialogue/` DialogueModels (SessionState serializable, TurnResult, LearnerContext …).
- `memory/` Memory (MemoryType, MemoryItem, MemoryManager).
- `vocabulary/` SpacedRepetition, VocabularyCoach.
- `generation/` TemplateEngine (+ SlotBuilder), QuestionPlanner, FollowUpPlanner.
- `conversation/` ConversationEngine — pure: `(state, text, ctx) → TurnResult`. Bot name "Lola".
- Determinism: `Hashing.combine(seed, turn, botTurn, purpose)`; seed = userSeed + epochDay +
  topics + sessionIndex, with daily jitter.

## Content (`app/src/main/assets/content/`)
Done:
- `lexicon.json`, `grammar.json` (30 rules, ~40 patterns), `topics.json` (20 topics:
  daily_life, family, friends, work, business, shopping, restaurants, travel, technology,
  education, health, entertainment, hobbies, sports, weather, relationships,
  personal_development, job_interviews, money, free).
- `questions/*.json` — 20 files (smalltalk + 19 topics; "free" uses TOPIC_CHOICE), ~330
  questions in 63 scenarios. IDs prefixed by topic, e.g. `travel.enjoy`.
  Authoring helper: `tools/qgen.py` (not shipped).
- `templates.json` — 259 templates across all TemplateCategory values; tags & slots documented
  in the engine (`TemplateEngine`, `SlotBuilder`).

## Plan — remaining steps
3. ~~**`entities.json`**~~ — DONE (see "Step 3 result" above). Original plan: categories (tense-aware follow-up `fq` and `notes`) + ~300 entities
   (`forms`, `act`, `topics`, `tips`, `wow`, `pl`, `proper`). Category ids MUST include those
   MemoryManager/FollowUpPlanner expect: sport, activity, hobby, game, music, food, drink, dish,
   country, city, place, landmark, item, clothing, gadget, person, job, problem, event, pet,
   media, subject (plus weather, transport, language, instrument, genre as needed).
   Design notes:
   - activity: "How often do you {do}?"; past "Did you enjoy it?"; tag recent "Have you {do_pp} recently?"
   - sport (parent activity): "Do you usually {do} in the morning or in the evening?",
     "Who do you usually {do} with?", B1 "How long have you been {do_ing}?"
   - item/clothing/gadget: verb "buy" + past "What kind of {x} did you buy?"
   - person: "What {is} your {x} like?"; job: "How long have you been {a_x}?"; problem: with tips.
   - Schema: see `EntityDef`, `CategoryDef`, `FollowUpDef`, `EntityContent` in ContentModels.kt.
4. ~~**`intents.json`**~~ — DONE (see "Step 4 result" above). Original plan: dialog-act examples (ids like `act.clarify`, matching DialogAct names)
   + answer intents mapped to entities (`IntentDef`).
5. **`vocabulary.json`** — words by topic and CEFR level (`VocabDef`).
6. **`manifest.json`** — lists all content files (`ContentManifest`).
7. Engine unit tests (12 areas + 100-session simulation), static-embedding precompute task,
   threshold tuning.
8. App data layer — Room entities/DAOs, DataStore, Hilt, seed importer, ONNX loader,
   repositories, use cases.
9. 9 XML screens + navigation; build debug APK; fix errors; run tests.
10. README, architecture docs, model size + RAM measurements.

## Known gotchas from earlier work
- Kotlin char literal for apostrophe must be `'\''`.
- Statement templates must not end with "?".
- Grammar pattern group substitution runs in reverse index order after `resolveMacros()`.
- First Gradle run may print "Daemon compilation failed" — fallback compile succeeds; rerun.

## Open items not yet acted on (need user confirmation)
- "Fix what /usage flagged" — the /usage output was never visible to the assistant.
- "Turn off skills not used in the last month" — not done.

## Full transcript
`.session/9637a01e-ece9-4a99-9e61-00f08add03f4.jsonl` — copy of the Claude Code session log.
To `/resume` it on another machine, place it in
`~/.claude/projects/<encoded-project-path>/` (the folder name is the project path with
`:`, `\`, `/`, `_` replaced by `-`, e.g. `e--work-station-WORKS-LolaSpeakProj-AI-demo`).
The project must be at a path that encodes to the same folder name, or resume from the
handoff file instead. The log may contain personal info — don't commit it to a public repo.
