# Smart Go 0.9.0 local release candidate

[Signed APK](../../artifacts/v0.9.0/Smart-Go-0.9.0.apk) · [Physical acceptance record](PHYSICAL-ACCEPTANCE.md) · [Josekipedia Guided](screens/03-josekipedia-guided.png) · [Guess](screens/04-josekipedia-guess.png) · [Phone QR](screens/07-phone-handoff.png) · [Review scoring](screens/08-review-score.png) · [Source explanation](screens/09-josekipedia-explanation.png)

The package is `cn.izis.local.smartgo.dev`, version code **15**, minimum API **25**. The APK uses the same signing certificate as the 0.8.0 Study and lights build installed during the earlier board session. Certificate SHA-256 `c204fc4827a15145ec1434901b163c35949c57e6982055e776691946cccb61bc`. APK SHA-256 `2622b4ac12c61ecee2face495c98259bf1c8e7ef2aa554cfe778a4a54fec0e43`. Previous signed APKs and checkpoints were retained.

## Corrections

| Finding | 0.9 correction and evidence |
|---|---|
| Stale Library work | A new edit, collection or screen cancels the debounce and signals the active query. The signal reaches the existing SQLite cursors and checkpoints in local loading, annotation backfill and hydration. Search still uses the same substring predicates, filters, sparse indexes and bounded initial cursor. Upgrades show an explicit index-update status. App first draw is logged separately from keyboard and ADB activity. |
| Scroll rendering | Existing row rendering is retained. The SwiftShader emulator results from 0.8 did not establish a bottleneck on the IZIS GPU. |
| Josekipedia navigation | The visible variation tree, move slider and original-line action are removed from Josekipedia. Explanations have space to wrap. Board, continuations, Previous, Return to start, Guided, Guess and Hint use the existing study tree. Ordinary Library Review retains the tree and slider. |
| Josekipedia numbering | The public player derives numbers from the one-based API child order and reserves the API position for a pass. The board and list match that numbering. Smart Go draws numbers above nine as well so those choices can be matched to the list. Coordinate references matching a continuation display its number and coordinate. Other references display their coordinate. Guess hides source continuation numbers until Hint. Personal variations retain their separate identity. [Josekipedia contribution guide](https://www.josekipedia.com/info/contributing.php) · [Public variation display code](https://www.josekipedia.com/player/js/player.js) |
| Browser-independent sources | CWI public catalogs, OGS history and supported SGF downloads remain native. Android’s picker handles SGF and supported archives, including the complete CWI archive. CWI, GoGoD, provider accounts and the Kifubara catalog use phone QR handoff. The hosted Kifubara import uses its documented opt-in upload and presents the returned URL as a phone QR. The emulator CWI handoff QR decoded to the public archive index. [Kifubara import API](https://kifubara.app/docs/import) |
| Takeover ownership and failure | Review identifies IZIS as owner of the variation, with the local desktop supplying analysis. A failed reply retains the same branch and offers Retry, Connection help and Return to Review. The existing job generation, request identity and node guards remain in the commit path. Analysis is attached to the request node after a successful move. |
| Review score | **Score position** reuses the Match count and shows dead-group marking, territory and neutral regions. It reads the current line’s captures, komi and rules, and distinguishes the provisional count, available AI estimate and original result. It creates no moves, result or passes. Japanese and Chinese counts are supported. An SGF with no rules prompts for a counting rule. Other recorded rules report that counting is unavailable. |
| Playing speed | Local Match and Local KataGo takeovers offer Very fast, Fast, Balanced and Deep. The update applies to the next opponent search that has yet to start. Existing teaching and review depth and opponent rank are independent. Lower visit/time budgets can reduce move quality. The updated companion gives opponent work queue priority. A job already running can finish first. |
| Misplaced stone | Occupied correction points use touchscreen instructions. LEDs guide missing stones on empty intersections. Red study classifications and educational overlays remain available. |
| Turn-light transitions | The lighting trace distinguishes synchronization, sensor loss, connection loss, game completion and background state. The trace records controller acknowledgments separately. The Match status shows desktop verification, teaching evaluation and AI thinking. |
| Coordinate report | The user closed the reported discrepancy as a placement-identification mistake. Coordinate mapping is retained and ordinary regression coverage remains. |
| Authenticated sources | One real Read19 two-visit position request passed with the locally available authenticated WebSocket configuration. The bearer-usage check requires a different credential. An authenticated Kifubara account was unavailable. Kifubara remote analysis and hosted review are labeled Experimental. |

## In-place installation

On the computer, use the authorized real-board ADB connection. Confirm the selected serial with `adb devices -l`. From the workspace root:

```bash
SERIAL='YOUR_IZIS_SERIAL'
adb -s "$SERIAL" install --no-streaming -r smart-go/artifacts/v0.9.0/Smart-Go-0.9.0.apk
adb -s "$SERIAL" shell am start -n cn.izis.local.smartgo.dev/cn.izis.izisbridge.MainActivity
```

The `-r` install retains app data. If Android rejects the signature, preserve the current installation and use the matching signing identity. For Match speed selection, run the companion from this workspace using the existing pairing and profile. During play the speed selection needs neither a restart nor a new match.

## Automated and physical status

The desktop suite passed **65** tests. The authenticated Read19 test passed separately. The physical board was disconnected. Optical lights, actual handoff, physical play and sustained memory, battery and temperature are open. See the [operator checks](PHYSICAL-ACCEPTANCE.md).

## Desktop opponent search benchmark

KataGo ran on the local workstation's CPU with one analysis thread, two search threads, and the six-block test model. Each preset used a fresh engine process and three identical seeded positions per board size. Medians are process round trips after warmup. Engine variant, model and workload affect timing. The 64-visit baseline represents the previous full-strength desktop visit budget in this standalone benchmark. It excludes IZIS sensors, network, teaching analysis and lamp updates.

| Setting | Visit budget | Time cap | 9×9 | 13×13 | 19×19 |
|---|---:|---:|---:|---:|---:|
| Previous 64-visit baseline | 64 | 30 s harness cap | 998 ms | 960 ms | 1,021 ms |
| Very fast | 16 | 0.35 s | 218 ms | 195 ms | 225 ms |
| Fast | 32 | 0.75 s | 396 ms | 392 ms | 407 ms |
| Balanced | 64 | 2 s | 933 ms | 985 ms | 1,355 ms |
| Deep | 400 | 8 s | 5,474 ms | 5,984 ms | 6,128 ms |

[Engine samples and ranges](evidence/desktop-katago-presets.txt)

The JVM build and tests succeeded with **51 passed and three skipped** in the default run. Android-specific charset and live-source fixtures use emulator tests. The Read19 live test passed on its separate opt-in run. [Default JVM suite and Read19 evidence](evidence/test-summary.txt)

## Library timing

Five `Kitani` searches used the same 97,833-game CWI seed as the 0.8 diagnosis, on the same API 25 emulator class with SwiftShader. Search timing starts at the last text edit and ends at the view’s first draw callback. Neither keyboard measurement nor accessibility inspection defines the app timing. The 0.9 run had some concurrent host load and establishes no isolated-search speedup. It measures the steady-state cost alongside the new cancellation behavior.

| Measurement | 0.8 median (range) | 0.9 median (range) |
|---|---:|---:|
| Final text edit to first result draw | 394 ms (369–714) | 443 ms (398–768) |
| ADB input command | 283 ms (276–344) | 343 ms (325–893) |
| ADB Back command | 196 ms (194–312) | 278 ms (226–999) |
| Host accessibility inspection | 1,275 ms (1,261–1,368) | 1,359 ms (1,303–1,772) |

The migration and first Historical browse together took 1,806 ms to first draw on this emulator. The steady-state measurements used the upgraded database. [0.8 diagnosis](../v0.8.0/library-performance/DIAGNOSIS.md) · [0.9 timing samples](evidence/library-ui.txt)

The final emulator interaction check rapidly edited and cleared the search, switched between Historical and Favorites, and left Library during a pending search. The final result followed the active query and collection, and the trace recorded an obsolete SQLite query being retired. [Interaction trace](evidence/library-switch.txt) · [Library search screen](screens/02-library-search.png)

The first emulator instrumentation pass discovered 33 cases, with four opt-in skips and three failures. The full 97,833-game CWI archive, international encodings, Josekipedia source order and Review capture Undo passed in that run. All three failed cases passed when rerun on the final APK. The rerun covered Binder cleanup and reconnection, retiring an obsolete Library search, and preserving the annotated SGF during cursor navigation. [Initial emulator run](evidence/android-instrumentation.txt) · [Corrected instrumentation rerun](evidence/android-targeted-final.txt) · [Delivered APK rerun](evidence/android-exact-apk.txt)

The isolated paired test passed with **three Android cases** on API 25, virtual sensor input, pinned TLS and real local KataGo. It exercised move verification, reply, capture correction, reconnection and save behavior. In two virtual moves, desktop verification returned in 28–37 ms and the polled reply appeared 1.94 s after move acceptance. These timings apply to the fixture and emulator. [Desktop proof](evidence/desktop-paired-virtual.txt) · [Paired Android proof](evidence/android-desktop-paired.txt) · [Virtual stage timings](evidence/virtual-timing-summary.txt)
