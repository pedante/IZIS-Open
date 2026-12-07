# Smart Go 0.7.0 follow-up

Scope is signed 0.7 verification and evidence collection. The application and desktop sources are at `f45c778`. The [signed APK](../../artifacts/v0.7.0/Smart-Go-0.7.0.apk) is package `cn.izis.local.smartgo.dev`, version code 12, SHA-256 `0804af6fca7db008cc2eb656426d6945847364f429686e644e7c2d56e88b4900`. The [provisional implementation report](../v0.7-corrections/IMPLEMENTATION.md) and [original audit](../v1-readiness/01_EXECUTIVE_REVIEW.md) remain the records of those phases.

## Full-game review

The earlier supplemental proof was stopped during the validation window. Its final runtime JSON records an empty completed-check list and `URLError: [Errno 104] Connection reset by peer`. It has no last request, last position or child-process timeline. The test visits every position, prints a progress line every 50 completions and records the first named check after the full loop. The reset could have occurred during shutdown. The record cannot establish a separate network or engine failure. [Original validation](../v0.7-corrections/evidence/validation.txt) · [Proof loop](../../desktop/tests/service_virtual_proof.py#L55)

A fresh run with the larger configured model on the CPU host produced 15 real results in 235.61 seconds before I stopped it. Individual jobs took 11.77–20.45 seconds. The paired status request and capabilities check completed in 10 ms. At the observed pace, the proof's first printed progress line would be roughly 13 minutes into the run. This reproduces a long silent window and separates slow inference from pairing. The historical reset's trigger remains undetermined.

The same 0.7 companion completed **326/326** sequential jobs with real KataGo 1.18.1 (Eigen CPU), the published Lionffen b6c64 19×19 model and two visits per position. The elapsed time was **42.255 seconds**, and median job latency was **134 ms**. Jobs used the root plus 325 main-line positions of the Ear-reddening Game. The test checked nonzero visits and full policy and ownership arrays for each result. The authenticated active match game ID and depth stayed the same. This was a low-visit workflow test. [Timing CSV](evidence/desktop-326-position-timings.csv) · [Recorded game source](https://smartgo.com/gogod.html) · [KataGo model](https://media.katagotraining.org/uploaded/networks/models_extra/lionffen_b6c64_3x3_v10.txt.gz)

The signed Android APK completed a separate **3/3** position review using the Fast setting (64 visits requested). I saved the generated evaluations, force-stopped the app, reopened from Library and showed the saved analysis. The saved tree contains one evaluation at each expected turn with the correct side to move, provider, model, rules, komi and requested visits. The original SGF properties and moves matched after removing the generated properties. [Completion](inventory/02-match-analysis/light-full-review-complete.png) · [Reopened](inventory/02-match-analysis/light-saved-analysis-reopened.png) · [Saved-tree probe](evidence/android-short-review.txt)

The first long Android run stopped visibly after **245/326** when that temporary companion process exited. The app retained the already generated results in the current review and offered its save action. The workflow restarts the main-line sequence after reconnecting. This interruption is separate from the earlier incomplete desktop benchmark. [Interrupted UI](inventory/08-dialogs-loading-empty-errors/dark-analysis-stopped.png)

The local companion fixes win-rate reporting to Black. Persisted settings contain rules, komi and the requested visits. The per-result JSON has no explicit `reportAnalysisWinratesAs` field for this route, even though its source is fixed. Keep this in view if results later need to be interpreted outside the existing provider-aware UI. [Companion query](../../desktop/izis_katrain/control.py#L391) · [Saved settings](../../app/src/main/java/cn/izis/izisbridge/StudyAnalysis.kt#L11)

The rerun completed **326/326 on the signed APK** with 64 visits requested, using the same model with four search threads. The completion was observed approximately seven minutes after submission. I saved the generated results and inspected the resulting SGF in the disposable app's Library. Exactly one generated evaluation was present on each of the 326 main-line nodes. The engine's turn and side to move matched each node, and the declared provider, model, rules, komi and requested visits were retained. All 6,146 alternate nodes were free of these generated evaluations. Removing the generated properties yielded the same canonical SGF as the publisher's record, including the recorded analysis, annotations and branches. The save button sits after the variation tree. A vertical swipe starting inside that tree is captured by the tree, so I scrolled from the navigation controls above it. [Completion](inventory/02-match-analysis/dark-full-review-complete.png) · [Save action](inventory/02-match-analysis/dark-full-review-save.png) · [Saved-tree probe](evidence/android-326-review.txt)

After a force-stop, the signed APK reopened the full game from Historical and rendered the saved Local KataGo candidates, candidate details and estimated territory. [Reopened review](inventory/02-match-analysis/dark-full-review-reopened.png) · [Candidate detail](inventory/02-match-analysis/dark-candidate-details.png) · [Territory overlay](inventory/02-match-analysis/dark-territory-overlay.png)

## AI-02 deterministic timeout and cancellation

**Passed on 0.7. Reproduced on the audited 0.6 checkpoint.** The standalone test compiles the original `StudyAnalysis` class from Git with a virtual monotonic clock, a scheduled handler and a deterministic Read19-compatible socket double. There are four sequential requests.

1. Complete A at virtual time 100 ms and immediately start B. Advance to A's 95-second deadline while B still has time. B must remain busy. An extra final response from A must have zero effect.
2. Advance to B's own deadline. Require one timeout completion. Its late final response must have zero effect.
3. Start and cancel C. Require cancellation with C's wire ID. Start D and deliver C's final response on the old connection. D must remain active with zero callbacks.
4. Deliver D's final result twice and advance past the remaining deadlines. Require exactly one successful callback.

The `f45c778` run passed. The same test on `94db334` failed at “A's deadline ended B.” This exercises request isolation and cancellation in the production state machine. Live provider cancellation acknowledgement was outside this check. [Regression](regressions/StudyAnalysisRegression.kt) · [Runner](regressions/run-ai02.sh) · [Result](evidence/ai-02.txt)

## CJK encodings

The probe compared every ordered node path and raw property map from the production byte parser against an independently strict-decoded Unicode input. It also checked the canonical UTF-8 round trip. The parser and serializer came from the built 0.7 JVM classes. For transcoded variants I kept the original text and changed only the declared charset and the bytes. [Probe](regressions/CorpusProbe.java) · [Results](evidence/sgf-encoding-results.txt)

| Input | Result |
| --- | --- |
| Korean `gibo.sgf`, original EUC-KR, plus MS949 and UTF-8 variants | All passed. 23 nodes each. |
| Japanese `kifu.sgf`, original UTF-8 and EUC-JP variant | Both passed. 23 nodes each. |
| Same Japanese record, Shift_JIS and Windows-31J variants | Both rejected. The multibyte bytes were strictly decodable before SGF tokenization. |
| Chinese `qipu.sgf`, original GB2312, plus GBK and GB18030 variants | All passed. 23 nodes each. |
| Four Chinese Fox games with undeclared UTF-8 | All passed. 152, 37, 114 and 107 nodes. |
| Simplified Chinese record encoded as Big5 | Input could not be represented in Big5 because it contains U+76D8. The synthetic Big5 regression below is independently representable. |

The original samples are publicly available. [Korean gibo](https://github.com/gxono/pgf-go/blob/main/doc/examples/gibo.sgf) · [Japanese kifu](https://github.com/gxono/pgf-go/blob/main/doc/examples/kifu.sgf) · [Chinese qipu](https://github.com/gxono/pgf-go/blob/main/doc/examples/qipu.sgf) · [Fox exports](https://github.com/Zhuang-A/dsh-go-sensei/tree/main/test/fixtures)

I also put the three original, independently encoded examples in one SGF collection and imported it with the signed APK's document picker. My Games showed all three titles in Chinese, Korean and Japanese. The same picker rejected the strictly transcoded Japanese Shift_JIS version with “Unexpected SGF token at character 285.” [Three successful imports](inventory/03-library-historical-sources/dark-cjk-imported.png) · [On-device Shift_JIS failure](inventory/08-dialogs-loading-empty-errors/dark-shift-jis-import-error.png)

**SGF-01 remains open for some declared multibyte inputs.** Encoding the comment in `(;FF[4]CA[Shift_JIS]SZ[9]C[表];B[aa])` produces `95 5C`. The byte parser treats the trail byte as an SGF escape and consumes the property delimiter. The parser silently returns one node instead of two. Big5 `許` (`B3 5C`) and GBK `乗` (`81 5C`) produce the same loss at this stage. Shift_JIS `ゾ` (`83 5D`) makes the lexer close the comment early and reject a valid file. Canonical serialization can reconstruct the intended syntax in the minimal two-node case and mask the bad parsed tree. Import logic can inspect the parsed tree before serialization, so the regression checks its actual structure. The mechanism is the ISO-8859-1 lexical pass in `readSgf(ByteArray)` and its bytewise escape scan. [SGF parser](../../app/src/main/java/cn/izis/izisbridge/StudyGame.kt#L52) · [Library import](../../app/src/main/java/cn/izis/izisbridge/StudyLibrary.kt#L168)

Keep this SGF-01 regression open before 1.0. Preserve affected originals and use a strict charset-aware transcode to UTF-8 before import. A focused correction should preserve the per-tree encoding contract and distinguish character bytes from actual delimiters before the SGF grammar runs. Require both the published Japanese fixture and an exact two-node assertion for each synthetic case.

## Historical archive limits

The archive reader allows 100,000 archive members, 512 MiB of expanded stream data and 12 MiB per SGF. The member budget counts directory and other non-SGF headers. The ZIP budget covers entry content. The TAR budget also covers headers and padding. Tested sizes are expanded bytes with the original directory layout. [Reader](../../app/src/main/java/cn/izis/izisbridge/HistoricalArchive.kt#L9)

| Collection | Actual or publisher evidence | Result under 0.7 limits |
| --- | --- | --- |
| CWI complete `games.tgz` | 103,583 tar members, 99,043 SGFs, 233,420,800 expanded bytes, largest SGF 26,745 bytes | **Rejects** at the member cap after 95,623 SGF callbacks. The index import transaction rolls back on terminal reader failure. |
| CWI complete, same SGFs repacked into one SGF-only ZIP | 99,043 ZIP entries, 138,092,580 expanded SGF bytes | **Passes the production archive reader** with all 99,043 callbacks. This checks the container budget. A full Archive-to-Library import and per-game validity were outside this probe. |
| CWI AlphaGo, Dosaku, Go Seigen, Jowa, Shusaku archives | Five original publisher tarballs, 156–891 SGFs each | All passed the production archive reader. |
| CWI Cho Chikun `.7z` | Publisher's download format | Requires conversion or a supported split package. No post-conversion budget measurement. |
| Full GoGoD | Publisher reports over 136,000 SGFs. Actual licensed release archive unavailable. | A single flat ZIP containing the whole reported collection exceeds the member cap. Split by date or publisher-provided subcollection and check each part. |
| Full ELF OpenGo bulk download | Publisher lists 3.2 GB ZIP | Exceeds the 512 MiB expanded budget for the bulk route. The app's supported single-game ELF download is a separate route. |

[Measured archive output](evidence/archive-results.txt) · [Index transaction](../../app/src/main/java/cn/izis/izisbridge/HistoricalIndex.kt#L105) · [CWI downloads](https://homepages.cwi.nl/~aeb/go/games/) · [GoGoD publisher](https://gogodonline.co.uk/) · [ELF publisher](https://smartgo.com/gogod.html)

The direct full-CWI import is a practical gap even though source subcollections fit. The verified SGF-only packaging works within the existing boundaries. For a licensed GoGoD collection, verify the member count, expanded total and largest SGF of each actual package before committing to a deployment format.
