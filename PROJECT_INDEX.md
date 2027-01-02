# NetOps Arena — Project Index

Quick architectural guide and component map for navigating modules, engines, content banks, persistence, and Compose UI.

---

## 1. Module Architecture & Dependency Graph

Gradle workspace defines **17 modules** (`settings.gradle.kts`):

```
:app
 ├── :core:model
 ├── :engine:quiz          ──► :core:model, :engine:subnet, :engine:topology
 ├── :engine:subnet        ──► :core:model
 ├── :engine:topology      ──► :core:model
 ├── :engine:anatomy       ──► :core:model
 ├── :engine:visualization ──► :core:model, :engine:topology, :engine:anatomy
 ├── :engine:ai            ──► :core:model, :engine:topology, :engine:anatomy
 └── :game:conductor       ──► every other :game:* engine, and each of them ──► only :game:core
```

- **`:core:model`** — Pure domain models (`ChallengeQuestion`, `ChallengeType`, `NetworkDomain`, `TopicNode`, `TopologyGraph`, `TopologyDeviceConfig`, `SubnetCalculation`, `ProtocolBlueprint`, etc.). Zero Android UI/DB dependencies.
- **`:engine:subnet`** — IPv4 CIDR calculation, subnet summarization, and procedural `SUBNET_BLITZ` challenge generation.
- **`:engine:topology`** — 2D network topology mutations, device config editing, greenfield/brownfield architectural verification (`minNodeCountByType`, `requireAllNodesConnected`, `maxPathCost`, wildcard `TYPE:FIREWALL` chokepoints, `ANY:`/`ALL:` device config selectors), auto-layout, and JSON codec (`exportJson`, `exportObjectiveObject`, `buildTopologyChallengePromptTemplate`).
- **`:engine:anatomy`** — Internal L2 switch / L3 router / MLS hardware pipeline models (including `sw_lacp_hash`, `mls_vxlan_encap`), step-by-step packet traversal simulation, JSON codecs (`AnatomyJsonCodec`, `ProtocolLabCodec`), and packet header dissection (`TAP_FIELD`, `DECODE_HEX`, `FLIP_BITS`).
- **`:game:*`** — The game "My company". `core` is the common language (parts, gear, kinds of sockets, technologies), `scheme` the drawing of devices and cables, `traffic` flows, queues and drops, `peering` neighbours and BGP sessions, `city` the map, buildings and the rival, `plant` racks, cords, power and cables in the ground, `economy` the ledger, `people` workers and departments, `events` stories and orders (`docs/game-events.md`), `learning` experiments of the bench and the first steps. Engines never refer to each other (a test checks it); `conductor` joins them (`Play`, `Advance`) and is the only one the app uses. In the app: `game/` (`Firm` keeps, saves and plays the game, notifications) and `ui/game/` (`GameScreen`, `LogicScreen`, `PhysicsScreen`, `CompanyScreen`, two skins in `Style.kt`).
- **`:engine:visualization`** — Unified Compose + math visualization engine (`VisualizationCanvasFrame`, `ZoomableCanvasViewport`, pinch-zoom, one-tap Fullscreen + Orientation Rotation `SENSOR_LANDSCAPE`/`SENSOR_PORTRAIT`, `UnifiedPathTraceVisualizer`, `UnifiedCompetencyVisualizer`).
- **`:engine:quiz`** — Answer evaluation (`EXACT_INPUT`, `ORDERED_SEQUENCE`, `MATCH_PAIRS`, `TOPOLOGY_FAULT_TAP`), SM-2 review interval scheduling, difficulty- and rigor-weighted domain mastery, single-pass 4-axis engineering `CompetencyProfile` scoring, XP & streak math, and prioritized drill selection.
- **`:engine:ai`** — LLM client (cloud OpenAI-compatible/Gemini endpoints via OkHttp), DataStore AI config, theme & configurable AI Cache policy persistence (`AiConfigStore`, `AiCachePrefs`, `AiCacheMode`), Live Network Simulator, AI Quiz synthesis, AI Topology Build Challenge synthesis (`generateTopologyChallenge`), AI single-question editor/creator, AI theory/manual article writer (`generateOrEditManualArticle`), and AI curriculum & inline hardware anatomy pack generation (`CurriculumTransfer`).
- **`:app`** — Android entry point, Blueprint NOC Console Compose UI (Material 3 with collapsible heavy sub-panels), `NetOpsViewModel`, `NetOpsRepository` (full CRUD + built-in override/hide/restore across Quizzes, Curriculum, Manual/Theory Articles, Notes, Wire Lab Protocols, Device Anatomy Scenarios, and Saved Topologies), Room persistence (**v8**), and static content banks.

---

## 2. File & Directory Tree

### `:core:model` (`core/model/src/main/java/com/warfarellen/netops/arena/model/`)
| File | Responsibility |
|---|---|
| `NetworkDomain.kt` | `NetworkDomain`, `CategoryInfo` (`isCustom`, `isOverridden`), `TopicNode`, `ChallengeType`, `GameMode`, `QuizDifficulty`, `ChallengeQuestion`, `ManualSection` (`THEORY_NETWORK`, `THEORY_DEVICE`, `GUIDE`), `ManualArticle` (`section`, `anatomyScenarioId`, `anatomyEmbedJson`, `isCustom`, `isOverridden`), `EngineerRank`, `TopicHealth` |
| `MasteryModels.kt` | `DomainMastery` (`weightedMasteryRatio`, `retentionPercent`, `l3SolvedCount`), `TopicProgressRecord` |
| `SubnetModels.kt` | `SubnetCalculation`, `SubnetEngine` compatibility object |
| `TopologyModels.kt` | `HopStatus`, `TopologyHop`, `TopologyNodeType`, `TopologyDeviceConfig`, `TopologyNodeSpec`, `TopologyLinkSpec`, `TopologyGraph`, `NodeConfigRequirement`, `TopologyObjective`, `TopologyEvaluation`, `TopologyEngine` compatibility object |
| `ProtocolAnatomy.kt` | `HeaderField`, `HeaderRow`, `ProtocolBlueprint` (`isCustom`, `isOverridden`, `sourceLabel`), `PacketChallengeKind`, `PacketDissectChallenge` |

### `:engine:subnet` (`engine/subnet/src/main/java/com/warfarellen/netops/arena/engine/subnet/`)
| File | Responsibility |
|---|---|
| `SubnetEngineContract.kt` | `SubnetEngineContract` interface |
| `IpCidrCalculator.kt` | Low-level IPv4 bitmask, network/broadcast/host range, CIDR summarization |
| `SubnetQuizGenerator.kt` | Procedural generator for adaptive/L1–L3 subnet blitz challenges (`EXACT_INPUT`) |
| `ModularSubnetEngine.kt` | Default `SubnetEngineContract` implementation |

### `:engine:topology` (`engine/topology/src/main/java/com/warfarellen/netops/arena/engine/topology/`)
| File | Responsibility |
|---|---|
| `TopologyEngineContract.kt` | `TopologyEngineContract` interface |
| `TopologyMutator.kt` | Immutable graph updates (add/remove/move/toggle nodes & links, device config, auto-layout) |
| `TopologyAnalyzer.kt` | Shortest path (weighted by link cost & device adminUp/status), cycle detection, single-link redundancy, objective & `requiredNodeConfigs` verification |
| `TopologyJsonCodec.kt` | JSON export/import (`exportJson`, `exportObjectiveObject`) and AI prompt template for topology graphs & objectives |
| `ModularTopologyEngine.kt` | Default `TopologyEngineContract` facade |

### `:engine:anatomy` (`engine/anatomy/src/main/java/com/warfarellen/netops/arena/engine/anatomy/`)
| File | Responsibility |
|---|---|
| `DeviceAnatomyModels.kt` | `DeviceArchitectureType`, `HardwarePlane`, `PacketFlowOutcome`, `HardwareComponentSpec`, `HardwareBusSpec`, `PacketStepState`, `PacketTraversalScenario` (`isCustom`, `isOverridden`, `sourceLabel`), `DeviceArchitectureSpec`, `TraversalSummary`, `AnatomyEmbedSpec` |
| `DeviceAnatomyEngine.kt` | `DeviceAnatomyContract` + `ModularDeviceAnatomyEngine` (L2 Switch incl. `sw_lacp_hash`, L3 Router, MLS incl. `mls_vxlan_encap`, `findScenarioById`) |
| `AnatomyJsonCodec.kt` | `toJson`, `parseAnatomyEmbedJson`, `scenarioToJson`, `parseScenarioJson`, `buildPromptComponentCatalog` |
| `ProtocolLabCodec.kt` | `toJson`, `parseJson` for full Wire Lab `ProtocolBlueprint` CRUD & overrides |
| `PacketDissectEngine.kt` | `PacketDissectEngineContract` + `ModularPacketDissectEngine` (tap-field, hex decode, bit-register flip evaluation & XP calculation) |

### `:engine:visualization` (`engine/visualization/src/main/java/com/warfarellen/netops/arena/engine/visualization/`)
| File | Responsibility |
|---|---|
| `VisualizationEngineContract.kt` | `VisualizationKind`, `ViewportTransform`, `PathTraceNodeLayout`, `VisualizationEngineContract` |
| `ModularVisualizationEngine.kt` | Zoom/pan scale clamping, serpentine S-curve path trace layout |
| `VisualizationViewport.kt` | `VisualizationCanvasFrame`, `ZoomableCanvasViewport` (pinch-to-zoom & pan), `FullscreenVisualizationModal` (one-tap fullscreen + orientation rotation toggle) |
| `UnifiedPathTraceVisualizer.kt` | Interactive hop-by-hop path trace canvas powered by `VisualizationCanvasFrame` |

### `:engine:quiz` (`engine/quiz/src/main/java/com/warfarellen/netops/arena/engine/quiz/`)
| File | Responsibility |
|---|---|
| `QuizEngineContract.kt` | `QuizEngineContract` interface |
| `ModularQuizEngine.kt` | Quiz grading, deterministic `shuffledRightIndices`, SM-2 spacing + retention decay, weighted `DomainMastery`, streak & XP formulas (`0 XP` on 0 correct), prioritized drill selection |
| `SkillMap.kt` | The map of skills: level by topic ratings, gaps that lower it, proofs from the other modes |

### `:engine:ai` (`engine/ai/src/main/java/com/warfarellen/netops/arena/engine/`)
| Path | Responsibility |
|---|---|
| `ai/AiEngineContract.kt` | `AiEngineContract` + `ModularAiEngine` (incl. `generateAnatomyEmbedForArticle`, `generateOrEditSingleQuestion`) |
| `../data/ai/AiConfigStore.kt` | DataStore (`"netops_ai_config"`) storing API key/endpoint/model, theme (`isDarkTheme`), and dynamic color toggle |
| `../data/ai/LiveNetworkSimulatorClient.kt` | Async OkHttp client for live incident simulation, AI quiz generation, AI curriculum + anatomy embeds, AI single-question creation/rewriting, and AI topology generation |
| `../data/ai/CurriculumTransfer.kt` | JSON import/export schema (including `anatomyEmbedJson`) and prompt builder for custom topics/categories/articles/questions |

### `:app` (`app/src/main/java/com/warfarellen/netops/arena/`)
| Path | Responsibility |
|---|---|
| `MainActivity.kt` | Edge-to-edge host (with `configChanges` for seamless fullscreen rotation), `TopDestination` (`arena`, `tracks`, `live_sim`, `manual`) with adaptive `NavigationBar`/`NavigationRail`, full-screen overlays (`ProfileScreen`, `QuizManagerScreen`, `TopologyStudioScreen`, `PacketLabScreen`, `DeviceAnatomyScreen`, `LiveNetworkSessionOverlay`, `ChallengeSessionScreen`) |
| `engine/NetOpsEngines.kt` | `NetOpsEngines` DI container holding all 7 engine contracts (`subnet`, `topology`, `anatomy`, `packet`, `quiz`, `ai`, `visualization`) |
| `data/NetOpsRepository.kt` | Combines static content banks with Room overrides/tombstones/custom items, merges `anatomyEmbedJson`, records solved results & SM-2 reviews |
| `work/AiWork.kt`, `work/AiWorkService.kt`, `work/AiWorkNotifications.kt` | AI generation that outlives screens: list of running/finished items with a journal, foreground service (`dataSync`) while the app is minimised, notifications |
| `ui/AiBackground.kt` | Process-wide holder of `AiWork` and of the generation state shown by screens; new generation code in `NetOpsViewModel` starts through `background.work.start(...)`, not `viewModelScope` |
| `ui/components/BackgroundWorkBar.kt` | Strip under every page and the list with stop / open / continue |
| `podcast/`, `ui/screens/PodcastPlayer.kt` | Theory read aloud with the speech engine chosen in the phone's settings: `PodcastPlaylist` builds the queue of course steps or article sections, `SpeechText` makes the text speakable, `PodcastController` plays it, `PodcastService` keeps it going with the screen off; the player is at the bottom of every page |
| `ui/usage/` | Spending on AI: `AiUsageController` writes every request to a model to `ai_calls` (via `LiveNetworkSimulatorClient.onCall`) and asks for key balances, `AiUsageReport` adds them up, `AiUsagePages` shows balance, totals, prices and the log of generations. Prices: `engine/ai AiPrices.kt`; requests inside one `AiRun` coroutine context are one generation |
| `data/local/NetOpsEntities.kt` | 10 Room entities (`engineer_profile`, `question_progress`, `session_history`, `engineer_notes`, `custom_categories`, `custom_topics`, `custom_questions`, `custom_articles`, `saved_topologies`, `custom_lab_items`) with `isDeleted` tombstone support |
| `data/local/NetOpsDao.kt` | Room DAO queries & reactive `Flow` streams |
| `data/AppBackup.kt` | Saves all data (database file + settings, never the API key) to a zip and loads it back; UI in `ui/components/BackupCard.kt` |
| `data/local/NetOpsDatabase.kt` | Room DB **v8** (`netops_arena.db`) with explicit migrations `1->2..7->8` |
| `data/content/TopicMapBank.kt` | Built-in domain categories (`CategoryInfo`) and prerequisite topic tree (`TopicNode`) |
| `data/content/ChallengeBank.kt` | Core hands-on L1/L2 questions (`EXACT_INPUT`, `ORDERED_SEQUENCE`, `MATCH_PAIRS`, `TOPOLOGY_FAULT_TAP`) |
| `data/content/BuiltInContent.kt` | Reads built-in lessons, cheat sheets and tasks from `src/main/resources/builtin` (Russian) or `builtin-en` (English) (format: `docs/builtin-content.md`) |
| `data/content/ProtocolHeaderBank.kt` | RFC packet bit-grids, hex frames, and Wire Lab dissection tasks |
| `data/content/TopologyChallengeBank.kt` | Interactive brownfield & greenfield (`topo_build_*_scratch`) `TOPOLOGY_BUILD` lab missions with initial graphs, device configs, and evaluation objectives |
| `data/content/FieldManualBank.kt` | Reference guides + authoritative RFC/man-page primary sources + mapped `anatomyScenarioId` embeds |
| `data/content/TheoryBank.kt` | Deep networking theory (`THEORY_NETWORK`: L1–L7, ARP/NAT/TCP/TLS/OSPF/BGP) and network device hardware theory (`THEORY_DEVICE`: Switch ASIC vs CPU, Router TCAM FIB, NGFW/LB) |
| `ui/NetOpsViewModel.kt` | Unidirectional UI state (`NetOpsUiState` incl. `manualArticles`, `protocols`, `anatomyArchitectures`, `hiddenBuiltIn*Ids`, `articleEditorAiDraft`), background pipelines, and CRUD actions for every database |
| `ui/theme/Color.kt`, `Theme.kt`, `Type.kt` | Blueprint NOC Console Material 3 dark/light tonal palette, SpaceGrotesk / PlusJakartaSans / JetBrainsMono typography, dynamic color toggle |
| `ui/components/NetOpsDesignSystem.kt` | `BlueprintScreenHeader`, `BlueprintSectionHeader`, `BlueprintModuleTile`, `BlueprintCollapsibleCard`, `BlueprintCollapsibleSection`, `AiCacheSettingsCard`, `AiCacheSettingsDialog`, `TopologyMissionLauncherDialog` |
| `ui/components/InteractiveTopologyCanvas.kt` | Memoized 2D interactive topology canvas wrapped in `VisualizationCanvasFrame` (zoom/pan/fullscreen rotation, gated link animation) |
| `ui/components/TopologyNodeConfigInspector.kt` | Collapsible per-device configuration editor (`adminUp`, IP/Loopback, MTU, VLAN, STP priority, OSPF area, BGP ASN, ACL policy, `customSettings`) |
| `ui/components/DeviceAnatomyCanvas.kt` | Interactive PCB/ASIC Control Plane vs Data Plane visualizer wrapped in `VisualizationCanvasFrame` |
| `ui/components/ManualAnatomyEmbedSection.kt` | Inline Reference Manual switch/device process anatomy player + AI diagram generator dialog |
| `ui/components/NetworkVisuals.kt` | `CliTerminalBox`, `TopologyPathDiagram` (`UnifiedPathTraceVisualizer`) |
| `ui/screens/ArenaHomeScreen.kt` | Blueprint NOC Command Center dashboard, XP/rank, daily drill, Theory launcher (`open_theory_tile`), AI Synthesis Deck, categorized module tiles |
| `ui/screens/TracksScreen.kt` | Mastery skill map, domain filters, weighted domain summary cards, weak-topic drills, custom/hidden topic & category restore, Quiz Bank trigger |
| `ui/screens/TrackStudioSheet.kt` | Bottom sheet for AI or JSON topic/category import, manual creation, and built-in hide/override |
| `ui/screens/QuizManagerScreen.kt` | Editable Quiz Bank browser with search, AI-Cache filter & cache settings dialog, category/type filters, hidden built-in restore |
| `ui/screens/QuizQuestionEditorSheet.kt` | Create/edit modal for all 5 non-choice question types (including live `TopologyObjective` checklist preview) + AI Question Editor assistant |
| `ui/screens/LiveSimScreen.kt` | AI provider & collapsible AI Cache configuration (`LiveSimLobbyScreen`), AI Topology Task launcher + interactive NOC incident simulator (`LiveNetworkSessionOverlay`) |
| `ui/screens/ManualScreen.kt` | 4-tab Reference Console (`Теория`, `Гайды`, `CIDR`, `Заметки`) with L1–L7/Device theory filter chips, inline ASIC/CPU embeds, collapsible CIDR/bookmarks cards, and full article/note CRUD + AI article creation |
| `ui/screens/ManualArticleEditorSheet.kt` | Modal bottom sheet to create, edit, delete/hide, restore, and AI-generate networking theory & guide articles (with inline ASIC JSON preview) |
| `ui/screens/ChallengeSessionScreen.kt` | Session runner with collapsible requirements & node palette, 1-tap `+ В базу` AI caching, and all 5 non-choice challenge runners |
| `ui/screens/PacketLabScreen.kt` | RFC Bit Grid Explorer + Wire Lab challenges with collapsible Hex/DeepDive panels and full protocol JSON CRUD/hide/restore (`ProtocolEditorDialog`) |
| `ui/screens/DeviceAnatomyScreen.kt` | L2 Switch / L3 Router / MLS Hardware Anatomy explorer with collapsible lookup tables/inspector/tap-check and full scenario JSON CRUD/hide/restore (`AnatomyScenarioEditorDialog`) |
| `ui/screens/TopologyStudioScreen.kt` | Freeform 2D topology editor with collapsible control panels (`metadata`, `add_node`, `trace`, `task_builder`, `ai_draw`, `saved`), AI topology generator, JSON import/export, Room persistence |
| `ui/screens/ProfileScreen.kt` | Callsign settings, the skill map (`ui/duel/SkillsScreen.kt`), collapsible Topic Analysis, Achievements, Recent Sessions, AI Cache, and Appearance cards |

---

## 3. Core Invariants & Rules

1. **Zero Multiple-Choice Questions (`SINGLE_CHOICE` / `MULTI_SELECT` removed)**:
   - Every challenge in static banks, Quiz Editor, and AI-generated sessions must use `EXACT_INPUT`, `ORDERED_SEQUENCE`, `MATCH_PAIRS`, `TOPOLOGY_FAULT_TAP`, or `TOPOLOGY_BUILD`.
2. **Strict `0 XP` on Unsolved Work**:
   - Sessions with `0` correct answers, unfinished challenges, unverified Wire Lab / Device Anatomy checks, and unresolved AI Live Sim incidents always award `0 XP`.
3. **No Answer Leaks in Questions**:
   - Scenario text, `cliOutput`, `inputHint`, hop `HopStatus`, and topology link labels must never spoil the exact expected answer (`SubnetEngineTest` verifies core bank invariants).
4. **Cross-Module Smart-Cast Safety**:
   - Properties from `:core:model` classes cannot always be Kotlin smart-cast across Gradle module boundaries; bind nullable fields to local `val`s before checks (`val src = objective.sourceNodeId`).
5. **UI Palette Discipline**:
   - General UI chrome uses calm Material 3 tonal surfaces (`surfaceContainerLow`, `surfaceContainer`, `outlineVariant`). High-contrast dark NOC colors stay scoped inside telemetry/hardware canvases (`CliTerminalBox`, `HexDumpInspectorBox`, `DeviceAnatomyCanvas`, `InteractiveTopologyCanvas`).
6. **Database & Preferences Compatibility**:
   - Keep `NetOpsDatabase` (`netops_arena.db`, **v8**) migrations intact (`1->2..7->8`) and preserve `AiConfigStore` (`"netops_ai_config"`).

---

## 4. Quick "Where to Change X" Guide

| Task | Primary Files |
|---|---|
| Add, edit, or test quiz questions | `QuizManagerScreen.kt`, `QuizQuestionEditorSheet.kt`, `resources/builtin/*.txt` and `resources/builtin-en/*.txt`, `TopologyChallengeBank.kt` |
| Edit networking theory, guides, or AI article writer | `TheoryBank.kt`, `FieldManualBank.kt`, `ManualScreen.kt`, `ManualArticleEditorSheet.kt` |
| Change XP, SM-2 intervals, or the level of a skill | `engine/quiz/src/main/java/com/warfarellen/netops/arena/engine/quiz/ModularQuizEngine.kt`, `SkillMap.kt` |
| Modify CIDR math or Subnet Blitz generator | `engine/subnet/src/main/java/com/warfarellen/netops/arena/engine/subnet/` (`IpCidrCalculator.kt`, `SubnetQuizGenerator.kt`) |
| Adjust topology validation, shortest path, or JSON schema | `engine/topology/src/main/java/com/warfarellen/netops/arena/engine/topology/` (`TopologyAnalyzer.kt`, `TopologyMutator.kt`, `TopologyJsonCodec.kt`) |
| Edit L2/L3/MLS hardware blocks, Wire Lab protocols & codecs | `engine/anatomy/src/main/java/com/warfarellen/netops/arena/engine/anatomy/` (`DeviceAnatomyEngine.kt`, `AnatomyJsonCodec.kt`, `ProtocolLabCodec.kt`), `DeviceAnatomyScreen.kt`, `PacketLabScreen.kt` |
| Add or rename a suggested AI service or model | `engine/ai/src/main/java/com/warfarellen/netops/arena/data/ai/AiService.kt` (addresses and names from the provider docs), then `AiReasoning.kt` for its thinking levels |
| Change what thinking models offer (on/off, effort levels) | `engine/ai/src/main/java/com/warfarellen/netops/arena/data/ai/AiReasoning.kt` (table by model id), `LiveNetworkSimulatorClient.withReasoning` |
| Modify AI prompts, response parsing, or provider settings | `engine/ai/src/main/java/com/warfarellen/netops/arena/data/ai/LiveNetworkSimulatorClient.kt`, `CurriculumTransfer.kt`, `AiConfigStore.kt` |
| Add a Room table or field | `app/.../data/local/NetOpsEntities.kt`, `NetOpsDao.kt`, `NetOpsDatabase.kt` (increment version + add `Migration`) |
| Add tests (non-Robolectric unit tests) | `engine/*/src/test/...` or `app/src/test/java/com/warfarellen/netops/arena/SubnetEngineTest.kt` |
