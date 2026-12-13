# IZIS Open 1.0 release acceptance

**1.0 is still a local release candidate.** The public downloads are the 0.9.2 release candidates that used the Smart Go name. For installation, use the APK and companion from the same public release. The board remains the supported target, and the ordinary Android assessment is archived. [Public downloads](https://github.com/pedante/IZIS-Open/releases) · [Install and pair](../smart-go/desktop/QUICKSTART.md)

The candidate has passed a clean emulator install, a signed upgrade on the M339, and the desktop setup runs below. Physical light visibility and stock-app sensing after handoff still need acceptance. This page records what was tested and what remains.

## Guided installer review

The Setup ZIP is a local review build. [Player instructions](../smart-go/desktop/QUICKSTART.md) · [中文测试记录](zh-CN/DEVELOP.md#引导安装测试)

| Check | What happened |
| --- | --- |
| Linux x86-64 | Extracted to a private path with spaces and Chinese characters. The complete route fetched KaTrain, checked its revision and model, verified the downloaded CPU engine and received a 9×9 move. A second extraction used an empty home, isolated login settings and a separate empty ADB server. Desktop setup succeeded and offered option 3 for later. Both used the existing Linux host and system dependencies. |
| M339 over authorized network ADB | The complete route used SDK apksigner. The board-only route used the known APK digest without SDK Build Tools. Both reinstalled the same signed 1.0.0-rc.1 over the existing candidate using Android's in-place update. Both verified version and read-back APK bytes. Before and after each run the 24 game files and encrypted credentials matched. These were neither first installs nor version migrations. No USB cable test. |
| Recovery | Overlaid the ZIP, selected update, skipped the board, removed the managed environment, interrupted its recreation after the environment configuration appeared and reran setup. The test game, analysis settings, profile, pairing key, certificate and pairing record retained identical hashes. Login registration and removal used a disposable XDG directory. |
| Running companion | The separate Linux startup script passed UDP discovery, authenticated engine warmup and a real KataGo analysis on an alternate port under a virtual display. The installer refused an update while that instance held the profile lock. The ordinary listener was already running, so the final start-now choice was exercised in a test double only. |
| Automated checks | 121 desktop tests passed. One isolated live-listener probe was skipped in this suite. Tests simulate missing tools, offline, unauthorized and multiple devices, a different model, an absent launcher, changed APK, unknown or mismatched signer, cancellation, timeout and failed read-back. ShellCheck passed for both Linux installation scripts. |
| Windows x64 | The hosted x64 job passed the guided install and update menus in a fresh directory with spaces and Chinese text. It used the source checkout without a bundled APK, checked the pairing key permissions and identity, and tested login registration, removal, reinstall and authenticated engine startup. A clean run from the extracted Setup ZIP and a physical Windows-to-M339 check remain open. [Passing hosted job](https://github.com/pedante/IZIS-Open/actions/runs/49175094383). |

The installer can find an existing adb, a local platform-tools folder or one under the configured Android SDK. It offers [Google's official download page](https://developer.android.com/tools/releases/platform-tools) if missing. The player reviews the SDK terms and extracts the tools. We did not add silent installation, permanent PATH changes or automatic authorization.

## Verified candidate

| Environment | Result |
| --- | --- |
| Android build | JDK 25, SDK 37. Version `1.0.0-rc.1`, code 18, minimum API 25, existing package `cn.izis.local.smartgo.dev`. Debug-signed with the existing upgrade-compatible certificate. Gradle assembly passed. JVM reported 64 tests, 61 passed and three skipped. Android lint reported zero errors and 72 warnings. |
| Clean API 25 emulator | Current candidate installed on a fresh Google APIs x86-64 image. Screenshot, Library, SGF, storage and coordinate-picker run reported 23 tests and zero failures, including optional fixture-dependent assumptions. [Actual theme captures](presentation/SHOWCASE.md). |
| Paired Android integration | Three tests passed with the candidate APK, real KataGo, authenticated TLS and the test-only simulated serial service. Covered confirmation, real AI replies and saving. |
| Physical M339 | Guided updater verified the installed bytes, version and signing certificate. All 24 game files and encrypted credential storage matched before and after the upgrade. Existing seven-move game and study cursor were available. All three Library layouts opened. Resumed Josekipedia at move 3, then exited. LED clear acknowledged, clean unbind and stock launcher foreground confirmed. |
| Physical match baseline | Previous renamed build preserved game ID, position, opponent and teaching settings when changing speed in a real match. It retained the speed across restart. Game remained in Unfinished Games. [Detailed acceptance record](../smart-go/ANDROID-EDITION.md#board-regression-record). |
| Linux x86-64 | Fresh install, repeat install in a path with spaces and Chinese text, official CPU-engine test, XDG startup registration and removal, reinstall, profile and pairing preservation, discovery, authenticated on-demand startup and real KataGo analysis. 99 desktop tests passed, one isolated-runner test skipped in the normal suite. A running companion blocked an install attempt. An in-place overlay update from the exact candidate ZIP preserved configuration and pairing. |
| Windows x64 hosted VM | Fresh Unicode-path install, engine smoke query, private key ACL inspection, repeat install with matching pairing, login entry creation and removal, uninstall and reinstall, then UDP discovery and authenticated startup with real KataGo. Actual login and Windows-to-M339 LAN were outside the hosted run. [Passing candidate job](https://github.com/pedante/IZIS-Open/actions/runs/49153976734) · [Verified run on main](https://github.com/pedante/IZIS-Open/actions/runs/49154582979). |
| Library performance baseline | All three layouts previously checked on the physical board in both themes. The 97,874-record historical corpus ran on an emulator. A separate physical scroll sample measured 13 ms median and 18 ms p95. [Method and screenshots](../smart-go/screens/library/README.md). |

The first updated Windows run stopped after uninstall because the PowerShell assertion tried to read a deleted registry value. Checking the returned registry properties fixed the test harness. The corrected run passed.

## Physical release gates

Use a disposable game and the actual M339. ADB sensor and command logs can identify state changes and acknowledgements. Camera footage and a direct observation can verify the lights and the interaction with the original Go app.

| Check | What constitutes a pass |
| --- | --- |
| Stock handoff | Exit IZIS Open Go and wait for cleanup. Open a stock Go application. The same stone placement and removal appear there immediately. Repeat once and leave the stock app on its original screen. |
| Optical guidance and buttons | Compare Night, Normal and Daylight at fixed room light and camera settings. Verify a featured green point, a blue candidate and a second page of hints are distinguishable. Use the actual bezel buttons to check the four fixed [short and long press mappings](../smart-go/MANUAL.md#use-the-buttons-and-lights) and record the screen outcome. |
| Real candidate match | Start a clear 9×9 local match, change speed while it is visibly thinking and on the human turn, play the LED-indicated reply, then save and resume. With a disposable setup, cover a capture and fixed-handicap placement or note where the operator encountered a problem. Keep the saved-game count and records under observation. |

Previous checks and remaining coverage are linked in the [0.9.2 record](../smart-go/V0.9_STATUS.md). [Exact photo checklist, storyboards and camera settings](presentation/MEDIA.md)

## Publish after physical acceptance

1. Record the model, launcher version, conditions and each result against the candidate. Keep private recordings outside Git until approved for publication. Fix repeatable failures and rerun affected checks.
2. Build the stable APK as `1.0.0` with a higher version code using the existing signing identity. Verify package, signer and the final APK bytes on an API 25 clean install and in-place M339 upgrade. Update the desktop updater's version, filename and digest in the stable bundle.
3. From the repository root run `python3 smart-go/package_installer.py` with the pinned APK in `smart-go/artifacts/v<version>/`. Inspect the companion and Setup ZIPs in its `review/` folder. Exclude runtime directories, bundled environments, credentials, signing files and manufacturer binaries. Verify ZIP contents and SHA256SUMS, and smoke-test its matching updater. Compare the final artifacts to the checksums after publishing.
4. Create the `v1.0.0` tag and GitHub release from the accepted commit. Attach the APK, companion ZIP, Setup ZIP and SHA256SUMS. Update download links after confirming the public files. Start with the [release notes](presentation/RELEASE-NOTES.md).

[Reddit draft](presentation/REDDIT.md) · [中文社区公告](presentation/ANNOUNCEMENT.zh-CN.md)
