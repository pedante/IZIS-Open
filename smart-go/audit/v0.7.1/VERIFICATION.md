# Smart Go 0.7.1 verification commands

The app and tests use the repository's JDK 25 and SDK 37 setup. Run Android commands from `smart-go/`. Keep corpus files on the test host or a disposable emulator.

## International SGF

Run the production parser regressions and lint. The Japanese fixture is the public UTF-8 `kifu.sgf`; the JVM test strictly transcodes it to Shift_JIS, Windows-31J and EUC-JP.

```sh
IZIS_JAPANESE_SGF_TEST_FILE=/path/to/kifu.sgf \
IZIS_ELF_TEST_FILE=/path/to/elf.sgf \
  ./gradlew :app:testDebugUnitTest :app:lintDebug
```

[Published Japanese fixture](https://github.com/gxono/pgf-go/blob/main/doc/examples/kifu.sgf) · [ELF game source](https://smartgo.com/gogod.html)

The host test compares parsed node paths and properties before checking the UTF-8 round trip. The Android instrumentation separately checks the device's charset implementations.

## Original CWI archive

For a repeatable full test, download the public original `games.tgz` and stage it in the target application's files on a disposable device. The test checks cancellation with rollback, all member callbacks, the import and duplicate counts, the stored rows, a Library search and an opened review position. It reports elapsed time, managed heap and process PSS in Logcat under `SmartGoCwi`.

```sh
serial='DISPOSABLE_EMULATOR_SERIAL'
pkg='cn.izis.local.smartgo.dev'
adb -s "$serial" push /path/to/games.tgz /data/local/tmp/smart-go-cwi.tgz
adb -s "$serial" shell run-as "$pkg" mkdir -p files/study-test-fixtures/historical
adb -s "$serial" shell run-as "$pkg" cp /data/local/tmp/smart-go-cwi.tgz files/study-test-fixtures/historical/games.tgz
adb -s "$serial" shell am instrument -w \
  -e class 'cn.izis.izisbridge.StudyDeviceTest#completeOriginalCwiArchiveImportsAndOpensFromLibrary' \
  "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
adb -s "$serial" logcat -d -s SmartGoCwi:I
```

[CWI original archive](https://homepages.cwi.nl/~aeb/go/games/games.tgz)

For an app walkthrough, open **Library → Historical → Sources → Import CWI ZIP or .tar.gz**, choose the original file, cancel once after progress appears, then import it again to completion. Search for `Kitani`, open the details, select **Review game** and advance a move. Keep the unmodified archive for repeat runs.

## AI-02 and full review

Run the accepted deterministic probe on the working source. It uses a fake monotonic clock and a socket double with the production request state machine. Set `KOTLIN_LIB` to the Gradle wrapper's Kotlin 2.3.21 lib directory and `JSON_JAR` to the org.json 20240303 JAR.

```sh
bash audit/v0.7-followup/regressions/run-ai02.sh --working-tree
```

Pass `f45c778` for the accepted 0.7 baseline or `94db334` to reproduce its predecessor's stale timeout. [Probe details](../v0.7-followup/regressions/README.md)

From `desktop/`, run the existing `tests/service_virtual_proof.py` in the desktop test environment with `IZIS_ELF_TEST_FILE` set to the public Ear-reddening Game and `IZIS_ELF_EXPECTED_POSITIONS=326`. Set `IZIS_TEST_KATAGO_MODEL` to a verified local model suitable for the host. The proof checks each engine turn, arrays and active-game isolation. [Repeatable desktop proof](../../desktop/tests/service_virtual_proof.py)

Set `SMARTGO_ANDROID_PROOF=1` and `IZIS_TEST_ADB_SERIAL` to the disposable emulator that has both APKs installed to include the three paired Android scenarios. Optionally point `IZIS_TEST_ADB` to the intended adb executable. Run the standalone sensor fixtures in the regular Android suite. [Android instrumentation runner filters](https://developer.android.com/reference/androidx/test/runner/AndroidJUnitRunner)

The [saved-review probe](../v0.7-followup/regressions/SavedProbe.java) remains available for checking a copied disposable Library record after Save and reopen.
