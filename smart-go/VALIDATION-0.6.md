# Smart Go 0.6.0 implementation and validation

The implementation starts at local commit `534decc` (Smart Go 0.5). The public remote reported `31ad837` at the start of implementation. The two local commits include gameplay, settings, pairing, analysis, sensor and lighting changes used by this version.

| Area | Files and integration |
| --- | --- |
| Library and gameplay records | `StudyLibrary.kt` indexes the existing `GameStore` and adds atomic local records and source metadata. The existing save format and resume path are available from Game details. |
| SGF and study position | `StudyGame.kt` preserves property values and branches, replays setup edits and passes and builds analysis queries. The review evaluator shares the capture implementation with `GoGame.kt`. The Java SGF parser investigated joins property lists into individual strings, so this version uses a small lossless tree reader for the Android path. The desktop proof uses KaTrain's already installed SGF parser. |
| Touchscreen and board | `MainActivity.kt` gives Library and Study home entries and hosts `StudyUi.kt`. Review shows the active move, mode, synchronization status, comments, board and move controls before notes and analysis. `StudyReview.kt` routes snapshots through the existing stability check and uses the existing `BoardHardware` and `LedController` sessions. |
| Analysis | `StudyAnalysis.kt` uses the existing KataGo response format and cloud connections. The desktop study requests use the companion's paired TLS and local engine queue. They create no desktop match. |
| Online sources | `StudySources.kt` implements public OGS history, individual GoGoD/ELF records, progressive Josekipedia requests and the separate Kifubara hosted upload. |

## Verified

- Android debug APK and instrumentation APK built with SDK 37 and JDK 25. Android JVM tests passed **34 of 34** with the two opt-in fixtures enabled. Android lint reported **0 errors and 46 warnings**.
- Desktop pytest passed **63 of 63**. The existing authenticated local KataGo proof passed its Chinese-rules analysis, physical proposal, real opponent move, capture removal, reconnect and save assertions before the new full-game checks.
- The APK installed on the API 25 emulator at **480 × 854**. Instrumentation reported 12 passing, 2 skipped desktop-only fixtures and 3 timeouts. Both new study tests passed. A separately packaged 0.5 build reproduced all three timeouts at the same assertions, in the two standalone gameplay fixtures and the LED lifecycle fixture.
- On the emulator, Library downloaded the publisher’s ELF SGF and showed the historical record with Comments and Complete AI badges. Study fetched Josekipedia live, displayed the Q16 star-point explanation and retained move 1 when switching from Guided to Guess. The two fixture-based instrumentation tests used the same ELF game and downloaded public Josekipedia subtree for storage, review and simulated sensor checks.
- The new paired desktop analysis endpoint returned live KataGo policy and ownership for the selected Josekipedia position. The paired full-game test returned evaluations for **all 326 positions** of the ELF record, accepted cancellation, and returned Human SL policy for a **7k** continuation from move 30. The full-game test used the published 19×19 Lionffen b6c64 network at two visits per position and the installed KataGo Human SL model for the rank check. The test confirmed the desktop match identity and position were preserved. [KataGo test network](https://katagotraining.org/extra_networks/)
- The ear-reddening GoGoD record from the official ELF download parsed with metadata, recorded evaluations and nested branches. All 326 main-line positions replayed in the JVM test. Export and re-import reproduced the SGF tree. The fixture remained outside the repository. [GoGoD / ELF single-record download](https://smartgo.com/gogod/?sgf=1846-09-11a)
- The live Josekipedia crawl covered **27 published positions** below node 69108, including its six continuations and nested descendants. Two subtree positions had explanations. The root and the opening star-point node were fetched to establish the recorded position. Code 0 is Ideal, 1 Good, 2 Bad, 3 Trick, and 4 Question, matching the source site's UI. [Public API description](https://www.josekipedia.com/info/tech.php) · [Starting node](https://www.josekipedia.com/db/node.php?id=69108)
- OGS returned 50 public history entries with a pagination link and a playable SGF from the documented endpoints. [OGS developer documentation](https://docs.online-go.com/)
- Authenticated Read19 returned a final result for the public Josekipedia study position using the app's KataGo query and WebSocket code. [Read19 WebSocket protocol](https://read19.com/en/guides/katago-wss-protocol)
- The APK reports version **0.6.0**, version code **11**, package **cn.izis.local.smartgo.dev**, minimum API **25**. The APK signature verifies and matches the 0.5.0 connections APK in the local artifacts directory. APK SHA-256 is `226c24db4680125733327866b754a4e644e3832502789fbcd970efd9797722d7`.

## Coverage limits

- The Companion Human SL option checks the loaded local engine command for the verified model. Ranked moves use the returned human policy. Full-strength play uses the standard model's searched candidates.
- The Kifubara remote-engine code uses the documented personal WebSocket URL. An authenticated Kifubara session and an actual hosted SGF submission still need verification. The hosted response is handled as a browser link. [Remote engine](https://kifubara.app/katrain) · [Hosted review API](https://kifubara.app/docs/import)
- OGS linking covers public games by player ID. Full-text search covers locally available SGFs. Untouched online-only games can be searched by the indexed metadata returned by OGS. Fox uses SGF import because a supported direct account-sync API could not be verified.
- Josekipedia fetches the published tree reported in `_children`. The API separately reports previously deleted variations as `_ghosts`. The test crawled one small public subtree. The release carries neither a bulk database dump nor a historical game collection.
- No physical IZIS board was attached. Physical acceptance requires the user's report after the [board checklist](PHYSICAL-ACCEPTANCE-0.6.md).
