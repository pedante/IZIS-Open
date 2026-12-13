# Library layout checks

[Compare the rendered layouts](../../MANUAL.md#browse-the-library)

The screenshots use the same Historical search for `Toshimi` in the public [CWI archive](https://homepages.cwi.nl/~aeb/go/games/games.tgz). Android instrumentation drew the app's root view into a PNG. The 480 × 854 profile uses 180 dpi. The phone and tablet profiles use 720 × 1280 at 320 dpi and 800 × 1280 at 160 dpi. These were API 25 emulator checks.

## Performance

The current archive produced 97,874 distinct games, 1,190 duplicates and 20 skipped records. The older 97,833-game snapshot was unavailable. Both builds used the same imported database on the 480 × 854 API 25 emulator at 160 dpi, with two virtual CPUs, 1 GiB RAM and SwiftShader.

| Measurement | Before, `2d69746` | Thumbnail list |
| --- | ---: | ---: |
| Historical first draw, three attempts (ms) | 189, 162, 164 | 184, 177, 173 |
| Median first draw (ms) | 164 | 177 |
| Median / 95th percentile frame (ms) | 13 / 18 | 11 / 17 |
| Android janky frames | 167 / 449 | 103 / 442 |

After a process restart, open Historical and reselect the tab twice. Read `SmartGoLibrary` firstResultDrawMs from Logcat. This includes the 120 ms search delay and ends at the first results draw, before all boards finish loading. Reset `dumpsys gfxinfo cn.izis.local.smartgo.dev`, then swipe four times from (228, 700) to (228, 260) and four times back. Use 290 ms per swipe with 400 ms pauses. Read the frame statistics from the same command without reset. These short runs describe one emulator and do not establish a hardware speedup.

## Physical IZIS

On the original 480 × 854 touchscreen at 180 dpi, all three layouts opened in both themes. Grid showed two columns. My Games initially cached four visible positions. Restarting with the thumbnail list selected reused those four, and the same eight swipes brought the cache to 24 positions. The restart took 676 ms to first results draw. The scroll sample measured 13 ms median and 18 ms at the 95th percentile, with 40 of 459 frames marked janky. This used the existing board Library. The large CWI comparison ran separately on the emulator.

## Regression checks

- Run `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`. Run the StudyDeviceTest and GoBoardViewTest instrumentation classes. Some existing tests require optional external fixtures.
- On a disposable profile, compare a saved 9×9 match before and after the ninth move, a 13×13 handicap SGF with a pass and a branch, and an online-only OGS row. The saved position should change, the four setup stones should remain, and the online entry should show a neutral square.
- Tap a thumbnail and return from details. Open page two, cycle through the layouts three times, and check the page label. Restart with Grid selected and check that the layout and cached positions are reused.

The app replays visible records serially and stores up to 160 board arrays in Android's cache directory, one byte per intersection. The page holds at most 40 rendered previews, each at most 320 pixels square. Android can discard the cache without affecting saved games.
