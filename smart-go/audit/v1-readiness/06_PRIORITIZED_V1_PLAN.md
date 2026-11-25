# Corrections proposed for approval

**Release decision — hold.** Repair SGF data integrity and branch attribution first. These are the two demonstrated P0 failures. Hold already-written personal records and original source files intact while determining which prior exports can be repaired reliably. Avoid overwriting ambiguous historical analysis with a guess.

Priorities reflect player impact. Evidence and estimated scope are independent of severity. “Reproduced” means the specified behavior occurred in a test or rendered app. “Source” means the implementation establishes the behavior. “Risk” identifies an outcome still requiring a targeted experiment. S indicates a localized change; M indicates a change spanning an interaction, storage format or adapter. Report links carry exact locations, reproduction steps, visual evidence and regression checks.

## Fix order

| Order | Priority and IDs | Smallest viable correction | Exit evidence |
|---|---|---|---|
| 1 | **P0 SGF-01** · reproduced · M | Decode using the actual root charset of each game in the collection. Preserve unknown properties and surface invalid input. | Compare comments, labels, unknown values and all branches independently after import → edit → export → reimport for the published fixture and the charset regression. [Code and fixture](03_CODE_AND_DATA_AUDIT.md) |
| 2 | **P0 AI-04** · reproduced on screen and in saved SGF · M | Attach each historical evaluation to its actual branch and position. Handle ambiguous legacy depth-only information explicitly; inspect already materialized personal records before any repair. | At equal-depth siblings, values survive note, export, restart and provider switch only on the originating node. Ambiguous historical values are never presented as a known evaluation. [Exact reproduction](04_AI_HARDWARE_INTEGRATIONS.md) |
| 3 | **P1 LIB-01** · reproduced · M; **LIB-04** · reproduced · M | Reconcile personal edits with an advancing match revision. Isolate unreadable records during enumeration and retain recoverable bytes. | Append and then fork a match with an existing note. Compare Continue, Review and independently reopened export. Truncate one disposable overlay and verify access to every healthy game. [Library](03_CODE_AND_DATA_AUDIT.md) |
| 4 | **P1 IO-01** · reproduced on API 25 · S/M | Opening the picker for a 1.5 MB game crashed Android. Replace full-document instance state with a bounded reference to the selected export. | Successful recreation and retry on API 25 within the document picker, equal exported tree, no stale state after cancellation. [Export](03_CODE_AND_DATA_AUDIT.md) |
| 5 | **P1 SGF-02** · reproduced · S; **SGF-03** · source · M | Apply FF4 recorded move semantics and render the board marks/labels that comments reference. Keep live move legality intact. | Valid recorded replacement and setup diagrams replay correctly; illegal free moves still fail. Comment, mark and label agree at asymmetric coordinates in both themes. [SGF](03_CODE_AND_DATA_AUDIT.md) |
| 6 | **P1 AI-01** · reproduced · M; **AI-02** · source · M | Separate the historical played move from ELF's marked recommendation. Give each cloud job its own timer and exactly one completion. | Published move 2 displays D4 as ELF’s recommendation and Q3 as played. Fast sequential requests crossing 95 seconds, late finals, cancel/retry and a provider change preserve origin and finish once. [AI](04_AI_HARDWARE_INTEGRATIONS.md) |
| 7 | **P1 TEST-01** · reproduced · S | Align mock validation and assertions with supported brightness, expose transport failures promptly and make the opt-in hardware job explicit. Start this alongside steps 1–2 so it can validate later changes. | The three inherited cases reach their final assertions at normal brightness. Fixture prerequisites and hardware skips are listed by name. Physical lamp timing is signed off on a board. [Test diagnosis](05_TEST_COVERAGE_AND_PERFORMANCE.md) |
| 8 | **P1 NET-01** · source · S; **UX-01** · observed/source · M | Allow standard local play with an available standard model while offline. Give keyboard/screen-reader users a way to select board coordinates for an alternative. | Start a clean offline companion profile with only the installed standard network and complete a move. Play corner and center alternatives and undo with accessible input. [Companion](04_AI_HARDWARE_INTEGRATIONS.md) · [Board](02_UX_UI_AUDIT.md) |

## Smaller corrections

| Priority | Finding and evidence | Approval scope and dependency |
|---|---|---|
| P2 | LIB-02 · source · M; LIB-03 · source · S/M | Fix ordering/grouping across pages, keep UI work bounded, and state or satisfy the actual scope of offline comment search. Test mixed personal/indexed data. Follow the overlay reconciliation decision. [Library](03_CODE_AND_DATA_AUDIT.md) |
| P2 | IO-02 · source · S | Budget total expanded archive work and preserve transactional cancellation. Check normal large archives at the chosen limit. [Archive](03_CODE_AND_DATA_AUDIT.md) |
| P2 | PERF-01 · source, device cost open · M | Measure review cursor writes; reduce redundant whole-document persistence while preserving restart position. Coordinate this with LIB-01. [Performance](05_TEST_COVERAGE_AND_PERFORMANCE.md) |
| P2 | AI-03 · source · S | Label the overlay as estimated ownership and preserve its perspective/units. [Analysis display](04_AI_HARDWARE_INTEGRATIONS.md) |
| P2 | HW-01 · source · S; UX-03 · observed · S/M | Show input routing, active mode and whether the current variation is unsaved without shrinking the board. Test Browse → Guided and draft Back on hardware. [Board routing](04_AI_HARDWARE_INTEGRATIONS.md) · [Review UI](02_UX_UI_AUDIT.md) |
| P2 | UX-02 · observed · S; UX-04 · observed · S; UX-05 · measured · S | Differentiate versions where users choose them, expose retry/configuration at the failed task, and expand effective tree/note hit targets to 48 dp. Each correction can ship independently. [Visual evidence](02_UX_UI_AUDIT.md) |
| P3 | UX-06 · observed · S | Hide or explain light-page controls while hardware is unavailable. [Study](02_UX_UI_AUDIT.md) |

## Release acceptance

1. Build and identify a single release candidate from the exact working source. Record application ID, certificate, version and artifact digest. Upgrade an existing board installation in place. Reopen a previous match, favorite, note, pairing and brightness preference.
2. Close both P0 issues and each P1 acceptance case above. Independently parse the exported SGF, walk both sibling paths and compare text and player-to-move as well as move count. Decide recovery for affected legacy data using preserved originals and test against copies.
3. Run the current JVM and desktop suites, lint and API 25 instrumentation on that candidate. Record passing, failing, skipped and unavailable tests separately. Publish a reproducible diagnosis internally for every remaining failure before release approval. Capture the result of normal paired Android → real companion play in addition to desktop-only proof.
4. Run journeys A–G on the candidate. Observe a canceled save/export, an interrupted save, low storage, the failure of one record and recovery after disconnect. Confirm there is no silent data loss or analysis attached to the wrong node. Confirm any provider promoted as available from within the app has been exercised with suitable access.
5. Sign the separate physical acceptance sheet with the exact candidate, firmware and density. Include capture undo in both restoration orders, passes, marker cleanup, late replies after navigation and handoff back to the manufacturer’s software. [Device checklist](PHYSICAL_DEVICE_ACCEPTANCE.md)
6. Record startup, interactive search/scroll, repeated Review navigation, memory and a 30-minute battery/CPU run on the target board. Use the emulator numbers as comparison data; agree hardware budgets from measurements on that target. Review outstanding P2/P3 items individually with the release owner.

The proposed scope preserves the board protocol, app identity, existing signed upgrade path, and the current Android and desktop architecture. It authorizes no implementation or publication.
