# IZIS Open release checklist

[RC4 downloads](https://github.com/pedante/IZIS-Open/releases/tag/v1.0.0-rc.4) · [中文开发指南](zh-CN/DEVELOP.md) · [Testing](TESTING.md) · [History](HISTORY.md)

## 1.0.0-rc.4 testing prerelease

RC4 (code 21) starts the permanent signing identity for all public builds. Android 7.1 requires a [one-time migration](../smart-go/desktop/QUICKSTART.md#one-time-migration) from RC3 and earlier. The updater stops on these APKs without removing data.

Verified APK Signature Scheme v2, minimum API 25, unchanged application ID and disabled debugging. On a disposable API 25 emulator a fresh production-signed preflight build launched, then the final Setup APK updated it in place at the same version code and launched. The app UID and first install time were unchanged. This check did not cover migration of real games. Both archives passed integrity and guide checks. The installer recognized the installed APK and the archived test builds. The M339, real accounts and full desktop installations remain for final testing.

## RC3 historical results

RC3 used version code 20 and the original debug signer. Stable 1.0 remains open. The [original acceptance record](https://github.com/pedante/IZIS-Open/blob/88f5601/docs/RELEASE.md) describes the exact files and test conditions. Later source changes require their own checks.

- Windows x64 hosted tests covered the [public ZIP](https://github.com/pedante/IZIS-Open/actions/runs/49236807873) and [automated Explorer launch](https://github.com/pedante/IZIS-Open/actions/runs/49282980232/job/151630309507). Linux x86-64 checks covered installation, upgrade, repair, uninstall and local engine play.
- API 25 emulator checks covered both languages and themes, RC2 upgrade with synthetic credentials, SGF retention, mock serial and simulated play with real KataGo. Provider transfer used synthetic values. No live paid requests were made.
- The reported physical Windows connection used RC2 with a workaround. No M339 was attached during RC3 acceptance. A real Windows sign-in, missing-tool setup, live providers and physical checks remain open.

### Installer transfer check after publication

To repeat the RC3 check use matching debug-signed APKs from that revision. Do not mix debug instrumentation with a production APK. On a disposable emulator with no configured accounts, install the matching app and the instrumentation APK built with `./gradlew :app:assembleDebugAndroidTest`. Run desktop setup in an extracted folder to create a test pairing certificate. From that folder set `IZIS_TEST_ADB_SERIAL` to the emulator serial and run `.venv/bin/python /path/to/smart-go/desktop/tests/provider_emulator_proof.py` with adb on PATH. The [host script](../smart-go/desktop/tests/provider_emulator_proof.py) and [instrumentation fixture](../smart-go/app/src/androidTest/java/cn/izis/izisbridge/InstallerTransferTest.kt) are test-only additions. They are excluded from release archives.

## Preparing a candidate

1. Review [notices](NOTICES.md), [security and signing](../smart-go/README.md#security-and-upgrades) and the [test guide](TESTING.md). Use the intended version and a higher version code. Follow the [release signing steps](../smart-go/README.md#release-signing). Verify the package, API level and signer with Android build tools against the previous signed APK.
2. For the next update allow the previous **production** digest alongside the new digest in the fallback for installations without apksigner. Keep pre-RC4 hashes in the migration stop list. Update the version and exact APK SHA-256 pin in `smart-go/desktop/board.py`. Place the signed APK under `smart-go/artifacts/v<version>/` with the expected name. From the repository root run `python3 smart-go/package_installer.py`. It writes into `review/` and can overwrite an earlier candidate there.
3. Inspect the explicit file list, both guides, license notices and line endings. Check SHA256SUMS, ZIP integrity and byte equality of the standalone and Setup APK. The Companion ZIP excludes the APK. Test these exact downloads on Windows and Linux. Preserve profiles, pairing and games through upgrades.
4. Record outstanding results against that candidate. Keep private captures out of Git. Only publish approved binaries through GitHub Releases. Stable release and community announcements require explicit authorization.

## Physical release gates

Use a disposable game and the actual M339. ADB sensor and command logs can identify state changes and acknowledgements. Camera footage and a direct observation can verify the lights and the interaction with the original Go app.

| Check | What constitutes a pass |
| --- | --- |
| Stock handoff | Exit IZIS Open Go and wait for cleanup. Open a stock Go application. The same stone placement and removal appear there immediately. Repeat once and leave the stock app on its original screen. |
| Optical guidance and buttons | Compare Night, Normal and Daylight at fixed room light and camera settings. Verify a featured green point, a blue candidate and a second page of hints are distinguishable. Use the actual bezel buttons to check the four fixed [short and long press mappings](../smart-go/MANUAL.md#use-the-buttons-and-lights) and record the screen outcome. |
| Real candidate match | Start a clear 9×9 local match, change speed while it is visibly thinking and on the human turn, play the LED-indicated reply, then save and resume. With a disposable setup, cover a capture and fixed-handicap placement or note where the operator encountered a problem. Keep the saved-game count and records under observation. |

Also verify initial number comparison and rejection, reconnection after reboot and address changes, a real in-place update with consent, both languages and themes, mistakes, teaching and review. Check optional provider transfer and login on a paired board with authorized accounts. Record direct observations separately from simulator results.
