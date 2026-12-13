# IZIS Open Go editions · compatibility assessment

**Archived assessment.** The project has since chosen to focus on the IZIS electronic board. The findings and proposed work below are retained for future reference.

**Recommendation B — ship Board Edition 1.0 independently.** Offer an experimental Android study preview alongside it only if the preview passes the isolation and device checks below. Otherwise defer the preview to 1.1 (C). Reserve full touchscreen matches for a subsequent milestone. This assessment introduces no flavors or new gameplay mode.

A phone user can already open a game, practice the next moves, explore a joseki and ask a paired computer for candidates. That makes a useful preview even without New Game. Label its scope at download and on first use. Offline personal SGFs must work without an account, computer or board. A full dual release (A) puts the stable board path at risk because a match crosses two different game controllers and a physical reconciliation protocol.

## What actually ran

The baseline was the installed 0.9.2 development APK, identical by SHA-256 to the local pre-change build. A fresh Android 7.1/API 25 Google APIs x86_64 emulator ran at 480 × 854, 160 dpi. Package and service checks showed no manufacturer launcher or serial service. The Android test package was absent for the baseline and removed before the final touchscreen exercise. A temporary emulator-only harness seeded a small SGF and isolated test pairing in private storage. No sensor data was injected for these checks.

| Exercise | Observation |
| --- | --- |
| Baseline cold launch, My Games, Josekipedia | Home rendered, the empty Library offered search, sources and layouts, and live Josekipedia returned 33 root continuations. |
| Renamed APK, Study | Chose R16, reached move 1 with White to play and a new explanation. The status reported touchscreen operation with the board unavailable. |
| My Games → details → Review | The thumbnail row identified the three-move 9×9 SGF. Guided review showed E5. Touch and navigation advanced to move 2 and offered G3. |
| Analyze this position → Local KataGo | Actual paired IZIS Open Companion and CPU KataGo returned win chances and candidates including E7 and C5. No board lease or serial mock was needed for study. Read19 and Kifubara were unconfigured and offered setup. Live cloud quotas and results were not tested. |
| New Game → Local Computer → Start game | Despite working pairing, the app stopped at “Board unavailable: Service unavailable — no automatic retry”. A playable digital match does not exist in this build. |
| Launcher | [API 25 app drawer](../branding/launcher-api25.png) and [physical M339 launcher](../branding/launcher-izis.png) both displayed the new name and icon. Adaptive masks and themed icons still need modern devices. |

**Earlier Library evidence.** The [layout and performance record](screens/library/README.md) and retained LibraryScreensTest and libqa harnesses show ordinary ActivityScenario launches, root-view captures and ADB interaction. Neither harness binds MockSerialService or redirects the hardware client. These were hardware-independent Library checks. The gameplay proof separately binds a test-only serial service. Old screenshots alone cannot establish every package installed on that emulator.

Reuse the [manual and public screenshots](MANUAL.md#browse-the-library), [phone](screens/library/phone.png) and [tablet](screens/library/tablet.png) checks. Prior API 25 profiles included 720 × 1280 at 320 dpi and 800 × 1280 at 160 dpi. The 97,874-game archive was measured on the emulator. The physical Library used its own records, with a 13 ms median and 18 ms p95 scroll sample. Compact, Thumbnails and Grid passed in both themes. These figures are historical baselines. No new corpus benchmark or Library redesign was performed.

## One project and two installable apps

After review, add an edition dimension to [the application module](app/build.gradle.kts). Keep the namespace and common Kotlin packages. Share the launcher artwork and tagline. Use edition names on download pages and in Settings.

| Gradle flavor | Application ID | Scope |
| --- | --- | --- |
| board | cn.izis.local.smartgo.dev | Preserve the key, version lineage, Keystore alias, data, pairing, serial AIDL, foreground connection, sensors, buttons, LEDs and clean return to the stock launcher. |
| android | org.izisopen.go | Proposed separate sandbox, fresh pairing, preferences, games and Keystore. Verify ID availability before distribution. Exchange SGFs explicitly. |

Keep GoGame, StudyGame, GameStore, StudyLibrary, StudyReview, SGF parsing, providers, StudyUi and GoBoardView in main. Share TrainingService session logic. Start with a small edition-specific capability and board adapter. Move manufacturer AIDL, BoardServiceClient and BoardHardware behind the board source set. Keep actual observations exclusive to the board. Android should report hardware unavailable, skip binding, polling, reconnect and LED work, and select touchscreen routing explicitly. Never synthesize an empty or matching sensor grid.

Move the connectedDevice declaration and board notification lifecycle to the board manifest and startup path. The current [manifest](app/src/main/AndroidManifest.xml) has no special serial permission. For a visible-only preview use a bound service, cancel or persist jobs on exit, and omit FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE and POST_NOTIFICATIONS when no other feature uses them. Remove CHANGE_WIFI_STATE and test removal of ACCESS_WIFI_STATE. Keep INTERNET and ACCESS_NETWORK_STATE for providers, connectivity and LAN discovery. Audit the merged manifests and verify manual pairing and discovery with current Android restrictions. Check [Android foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device) before adding any background work. Never claim a connected board for phone study.

## Remaining work and estimates

Estimates are engineering days for one developer including focused tests, excluding store review and hardware availability. Rows overlap. Budget roughly **1–2 weeks for the preview** and **another 4–7 weeks for full play and regression testing**.

| Area | Work and risk | Estimate |
| --- | --- | --- |
| Flavor isolation and packaging | Split startup and manifests, verify both builds, keep board updater signer and digest checks, distinguish release assets and CI tasks. High impact if the wrong artifact ships. | 2–4 days |
| Library, Review, Josekipedia | Reuse layouts and cache. StudyReview defaults common sizes to physical routing. Default to touch, remove sensor controls and unavailable banners, keep Guided and Guess. Check notes, variations and offline recovery. | 1–2 days |
| Study AI | Reuse TrainingService.reviewQuery, StudyAnalysis and study_analyze/poll/cancel. Verify cancellation, full-line and regional analysis, provider setup and temporary AI variations. These variations have different persistence from matches. | 1–3 days |
| Phones and tablets | Test small portrait, landscape, large fonts, cutouts, keyboard, navigation insets and split screen. Keep the board square and the action dock reachable. Allow scroll or a wider side panel only where controls clip. Test precise 19×19 placement and accessibility. | 1–3 days |
| Digital input and cloud play | MainActivity.match attaches point input only for analysis. TrainingService.startGame requires a fresh empty snapshot. advanceCloud waits for sync.fresh. Add explicit touch selection, optional confirmation and a single legal commit through GoGame. Gate AI on turn, revision and pending request. | 3–5 days |
| Desktop matches | The companion owns KaTrain games. Its physical_proposal, observe and readiness checks require observations. Negotiate a digital capability and an authenticated, idempotent move operation with lease, game ID, revision, turn and legality checks. Share commit and AI scheduling, reject stale replies, keep old companion study compatible. | 4–7 days |
| Teaching and captures | Preserve provisional teaching evaluation, retry, keep and feedback. Replace physical restoration and prisoner removal with digital rollback and automatic rule-derived captures. Test ko, suicide and undo. | 3–5 days |
| Handicap and scoring | Initialize fixed stones and White to play in the authoritative controller. Check provider support. Remove only physical readiness gates from digital pass, two-pass scoring, dead/neutral marking, agreement and resumption. Keep rules, komi and result validation. | 3–5 days |
| Unfinished games | GameStore saves records, but desktop resume restores controller state and physical synchronization. Persist input mode and pending turn, resume once by ID, handle process death during a search, avoid replaying a committed move. Preserve old records. | 2–4 days |

## Delivery gates

1. Freeze a signed Board Edition baseline. Build both flavors in CI. Install side by side, upgrade over existing data, compare game IDs, SGFs, credentials and pairing, and check rollback procedures. Keep the existing updater pinned to its actual release until a new signed release is published.
2. Ship the preview only after hardware-free cold start, rotation, process death, offline import/export, search, all layouts, review branches, notes, Guess, Josekipedia cache, local and cloud error paths pass. Hide New Game, physical setup, unfinished-match resume and hardware-only actions in this preview. Run API 25 and modern Android phones and tablets in both themes. Check permission denial, network loss and privacy of exported records.
3. Before full play, test both controllers on 9×9, 13×13 and 19×19, human and AI first, captures, handicap, teaching, repeated taps, pass, resign, scoring, interrupted save and reconnect. Verify session ownership when a phone and board share a companion. Repeat real-board timing, LED cleanup, physical buttons and manufacturer recovery after every shared service change.

### Optional “Use with an IZIS board”

Place a dismissible information entry in Help or Settings. Explain that Hall sensors detect physical stones and LEDs guide placement, corrections and suggestions. List only the tested UniWin M339 with stock launcher and API 25. Obtain permission for actual full-board and lit-intersection photographs before publishing. No verified reusable hardware photos were identified in the public assets. Provide accessible captions, an independent-project notice, and links to the [Board APK release](https://github.com/pedante/IZIS-Open/releases/tag/v0.9.2-rc.2), [installation guide](desktop/QUICKSTART.md#install-on-izis) and [hardware documentation](../hardware/README.md). Point the APK button at the signed Board asset when published. No remote installation, required pairing or onboarding gate.

## Board regression record

- The original Settings Back test failed with Home instead of Match even without an edit. MainActivity.parentPage lacked the entry origin. The old direct speed picker did not itself navigate Home. Theme recreation could disconnect the service. Speed-only autosaves changed the desktop revision and invalidated guidance. The fix returns to the live match, waits for in-flight polling, and keeps a running search's budget. No saved game is reopened by the setting.
- JDK 25 offline debug build, test APK and 64 JVM tests passed. Lint reported 0 errors and 72 warnings. Desktop pytest passed 99 with one skip. The isolated real-engine proof checked the companion title and icon, TLS, play, capture correction and reconnect. The paired API 25 run passed three tests with simulated serial input. The standalone Settings regression passed. Study, view and storage instrumentation plus temporary fixture setup reported 23 tests including fixture-dependent assumptions.
- Physical M339 in-place installation preserved the signing certificate and all 23 game files byte for byte at upgrade. Pairing worked without re-entry. Playing added one 9×9 test game. Normal desktop synchronization also rewrote a previous record during play, so the byte comparison applies at upgrade only.
- In the live 7k interactive teaching game, tested Settings Back, Fast, Deep and Balanced, the direct picker, light/dark recreation and automatic confirmation toggled back. After restarting and continuing, Deep was still saved. At seven moves, changing Fast to Balanced returned directly to White's turn with the same ID, SGF, path, players, teaching and analysis options. There were 24 records, including the single test game. Physical moves continued, placement guidance tracked the board and LED acknowledgements were logged. Save and leave followed by Exit returned to the stock launcher with a clean release.
- The desktop budget test explicitly changed presets mid-search and verified the next request used 400 visits and an 8-second cap. Physical changes also occurred around AI turns, but exact in-flight timing and visible LED colors were not independently measured. LED brightness and depth setters were inspected, not independently exercised in the live match. Teaching mode is a game setup choice. Windows startup migration and modern launcher masks still need device checks.
