# Smart Go 0.8.0 validation

The signed Android build is from local commit `5b8e1d2`. The preserved 0.7.1 source checkpoint is `97cd0f9`. The original 0.7.1 APK still hashes to `324c8ed87354c2cc6c2ece814e4403358bee8d235b0cf8f3b6c5beb4b9752ec5`.

| Artifact | Verified value |
|---|---|
| Application ID | `cn.izis.local.smartgo.dev` |
| Build | 0.8.0, version code 14, minimum API 25, same debug signing configuration used by 0.7.1 |
| SHA-256 | `bdc636e77161143d067cf6fa01d64ee5b5b0c4395a92f0dba6ce9c2c7a824016` |
| Signing certificate SHA-256 | `c204fc4827a15145ec1434901b163c35949c57e6982055e776691946cccb61bc` |
| Install | In-place upgrade on the disposable API 25 archive profile. Before editing the fixture in 0.8, the saved favorite with its original line, personal branch and note exactly matched its preserved SHA-256, `ed4932d14dbc744e5acfeb248c945f75d7d11225fcc51e4ff8776b491643804b`. |

## Regression results

| Check | Result |
|---|---|
| Android build and JVM | JDK 25, SDK 37. assembleDebug, assembleDebugAndroidTest, testDebugUnitTest and lintDebug succeeded. 51 JVM tests passed, one authenticated Read19 test skipped. Lint reported 52 warnings and zero errors. |
| Android instrumentation | 32 discovered, 28 passed and four opt-in assumptions skipped in 480.188 seconds. Three paired cases passed in the separate local companion run. The remaining opt-in requires physical lamps. |
| Desktop | 64 pytest cases passed. The local companion exercised 326 matching ELF positions, cancellation, ordinary AI play, captures, duplicates, correction and reconnect. The deterministic delayed-response AI-02 probe passed. |
| Android analysis walkthrough | The signed app paired with a real local KataGo engine from the Review setup form, analyzed a position and the full three-position line, saved, restarted and reopened. SavedProbe verified the engine turn, player, model, 64 visits requested, rules, policy and ownership on all three original nodes. The personal sibling had zero generated evaluations. Removing the generated properties reproduced the original canonical SGF. |
| SGF export and import | Exported the annotated favorite to Downloads through the Android document picker. All 85,755 bytes matched its saved SGF (SHA-256 `e3da6c15036e413d614d21302705776c81b7ac33ef2c80bfc9919c2d8e2e5c86`). Import SGF → I played created a separate My Games record. Its stored SGF matched the export, including the personal branch, note and generated analysis. |
| AI takeover | Local KataGo played the first move of an unsaved variation. Ending the match and explicitly choosing Discard returned to game details. |
| Accessibility | The Android accessibility-click test opened the coordinate dialog and submitted E5. Coordinate tests include A1, J9, Z25, skipped I and invalid rows. The enlarged-font capture uses 1.3× system font scale. The note-editor capture includes the keyboard. |
| Cached study | With no active default network the signed app opened the cached root and presented 33 source continuations. Guided, Guess, hint availability, board input settings and note editing were inspected on the emulator. |

The initial paired rerun reached a false failure in its wrong-color test. The real AI had already played at the hard-coded test coordinate, so adding another stone at the same coordinate left the observation unchanged. The fixture now chooses an empty point from the actual position. The rerun passed, including all three paired Android cases.

[Host results](evidence/host-tests.txt) · [Device results](evidence/device-tests.txt) · [Visual comparisons](gallery.html)

## Large collections and performance

Using the original 99,043-file CWI corpus, cancellation rolled back all pending records. The completed import produced 97,833 unique games, 1,190 duplicates and 20 invalid files. Library search opened Go Seigen versus Kitani Minoru from April 1933 and the first move was `pd`. The international charset tests ran on both the JVM and Android.

- On the final API 25 suite, import took **325.0 s**, compared with **279.5 s** in the 0.7.1 report. Peak sampled process PSS was **78.7 MiB**, compared with **61.4 MiB**. The emulator heap limits, starting memory and concurrent host workloads differed. Bulk import parity remains open.
- On the upgraded 97,833-record profile the first Historical result page was visible at the first UI inspection after the tab switch, in **1.58 s dark** and **1.24 s light**. This includes inspection time. The SDK 25 cursor now limits the first result batch and falls back when duplicate groups require additional rows.
- A broad search for Kitani, including typing, keyboard dismissal and UI inspection, took **13.36 s** to verify a matching row. The search-and-scroll sample recorded 228 frames, 71% janky, p50 20 ms, p95 40 ms and p99 73 ms during concurrent testing. This is a remaining responsiveness concern. The prior 0.7 measurements used 30,190 mainly metadata-only records and a different query.
- On a 100,090-byte annotated fixture, 201 cursor transitions took **503 ms**. The game file stayed byte-for-byte identical and the final cursor occupied 97 bytes. Another redesign run recorded 304 ms. The 0.7 report measured 404 ms.

[Device timings and corpus counts](evidence/performance.txt) · [0.7.1 measurements](../v0.7.1/IMPLEMENTATION.md)

## Scope of verification

Android screenshots use an API 25 emulator at 480 × 854 pixels and 160 dpi. Archive, pairing and match fixtures were disposable. The gallery compares representative states in each of the nine original categories. Desktop captures use an isolated Linux KaTrain window. Source records, theme, board size and position can differ between paired screenshots.

Physical sensor accuracy, real LEDs, occupancy-only color confirmation, glare, sustained device temperature, hardware battery consumption and human TalkBack use require the [board acceptance procedure](BOARD_ACCEPTANCE.md). Authenticated Read19 and Kifubara sessions and licensed GoGoD content remain unverified. No release was pushed or published.
