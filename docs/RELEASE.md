# IZIS Open 1.0 release acceptance

## 1.0.0-rc.3 testing prerelease

[Downloads and SHA256SUMS](https://github.com/pedante/IZIS-Open/releases/tag/v1.0.0-rc.3) · [English guide](../smart-go/desktop/QUICKSTART.md) · [中文安装说明](zh-CN/INSTALL.md) · [Translation guide](LOCALIZATION.md)

The reported physical Windows connection and operation succeeded on **RC2 after a workaround**. RC3 has a new installer and bilingual UI. No physical M339 was attached during the RC3 tests. Approval for stable 1.0 is still open.

### Packaging and installation

- The original RC2 Setup ZIP had LF endings in all four BAT files. The main launcher mixed non-ASCII text, code page changes and GOTO branches. The [Windows comparison](https://github.com/pedante/IZIS-Open/actions/runs/49189349451) reproduced command fragments including `rlevel"` and `nstall` and exited 1. It did not reproduce the exact `se` fragment or isolate a single cause. The four corrected installer launchers are ASCII without a BOM, packaged with CRLF and no GOTO or code-page switch. Python handles the guided menus. The separate Gradle BAT wrapper is ASCII with CRLF and all four distinct GOTO targets resolve. All checked SH files use LF.
- **[Windows x64, final Setup ZIP](https://github.com/pedante/IZIS-Open/actions/runs/49236073586)**. The job checked the GitHub draft asset digest `7151783547e2f2f6813e89d4e9f51307098b782a5ca5101afa7add963507730d`, extracted it under a path with spaces and Chinese text and ran the BAT from Command Prompt and PowerShell. Windows shell Open launched the guided Python process. The job covered installation, update, Chinese repair, optional setup skip, key permissions, startup registration and removal, uninstall, reinstall, pairing identity and a live local engine probe. 62 tests passed, two skipped in the batch, then the separate probe passed. The [read-only public ZIP rerun](https://github.com/pedante/IZIS-Open/actions/runs/49236807873) passed after publication. Downloaded all four published files, checked SHA256SUMS against the local manifest and verified the embedded and standalone APKs were identical. A separate [automated Explorer double-click](https://github.com/pedante/IZIS-Open/actions/runs/49282980232/job/151630309507) verified the public ZIP digest, extracted a fresh copy, selected the launcher by full path, checked the pointer was over its file row, double-clicked and verified that its cmd process started the Python launcher for `guided.py`. Earlier attempts stopped before clicking when the file selection or pointer target could not be verified. No operator was present. A real Windows sign-in and missing-tool bootstrap still need checking.
- **Linux x86-64, same ZIP**. Installed in a fresh private path with Chinese characters and spaces. Verified the pinned KaTrain tree and model, measured the KataGo download and obtained a test move. Updated using existing files, repaired in Chinese, removed and reinstalled Companion. Configuration, private key, certificate and pairing record hashes matched after removal. Local desktop tests passed 133 with one live probe skipped. The standalone APK and the APK inside Setup matched. Both ZIPs passed integrity, line ending and guide link checks.
- **Android**. Package `cn.izis.local.smartgo.dev`, version code 20, minimum API 25. Verified with apksigner against the existing debug signing identity. JVM tests passed 62 with three skipped. Android lint reported zero errors and 73 warnings. The [resource check](https://github.com/pedante/IZIS-Open/actions/runs/49235873101) found 1,013 matching English and Simplified Chinese string IDs and format signatures.

### Board app and companion

- **480 × 854 API 25 emulator**. The signed candidate instrumentation run reported 41 tests and zero failures, with some tests skipped by assumptions for unavailable external fixtures, live desktop and physical hardware. Captured both languages and both themes for Home, Settings, Connections, New Game, styles, game options, library and study. The selected guide images show real views. Dialog captures exclude the system bar. Tested language changes during a match, Settings returning to that match and a study variation staying selected. An early mock sensor test failed before language selection. The fixture now supplies a second stable empty frame before placement. The isolated test and two full reruns passed. Sensor timing, LED limits and allowed hardware commands were unchanged.
- **Upgrade and restart**. On the disposable API 25 emulator, seeded the published RC2 with a two-move game, light theme and a synthetic encrypted value. Installed the APK extracted from RC3 using Android’s in-place update. Verified the SGF, preference and decrypted value hash, chose Simplified Chinese and checked the language and same data in another process. This tests Keystore survival with a synthetic value. No real account data was used.
- **Online AI**. Checked the [Read19 key](https://read19.com/en/developers), [Read19 KaTrain URL](https://read19.com/en/guides/katrain-cloud-engine) and [Kifubara personal URL](https://kifubara.app/katrain) formats against the providers’ instructions. Synthetic tests covered cancellation, wrong computer, confirmation, hidden input, TLS pin rejection, a Chinese HTTPS page and form submission using an Android Keystore certificate, and refusal to overwrite without confirmation. Saving and connection testing are separate. No live provider account or paid request was used.
- **Simulated board**. The packaged Chinese companion ran real local KaTrain and KataGo with TLS, full-grid simulated observations, analysis and cache reuse, an opponent reply, placement confirmation, wrong-color correction, captures, duplicate and stale rejection, reconnect and history retention. A separate three-test API 25 run with a disposable pairing fixture passed pinned TLS controls, automatic moves, manual confirmation, a real opponent and saving. This used an existing test identity and did not exercise the human approval dialog.

### Installer transfer check after publication

The extracted RC3 Python installer sent three random test values in separate one-use sessions to the published board APK on the API 25 emulator. With both English and Chinese installer prompts, the Read19 analysis key, Read19 KaTrain URL and Kifubara personal URL all passed certificate comparison, TLS, computer fingerprint matching and Android Keystore read-back. The fixture supplied a test computer identity, simulated hidden paste and used a loopback ADB tunnel. It made no request to a provider. The test only checks transport and storage.

To repeat on a disposable emulator with no configured accounts, install the matching app and the instrumentation APK built with `./gradlew :app:assembleDebugAndroidTest`. Run desktop setup in an extracted folder to create a test pairing certificate. From that folder set `IZIS_TEST_ADB_SERIAL` to the emulator serial and run `.venv/bin/python /path/to/smart-go/desktop/tests/provider_emulator_proof.py` with adb on PATH. The [host script](../smart-go/desktop/tests/provider_emulator_proof.py) and [instrumentation fixture](../smart-go/app/src/androidTest/java/cn/izis/izisbridge/InstallerTransferTest.kt) are test-only additions on the rc3 branch. They are excluded from release archives.

### Still open

Repeat the [physical checks below](#physical-release-gates) on the M339 with RC3. Include a real Windows user session, number comparison and rejection, reconnection after reboot and address changes, in-place upgrade of a real profile, games in both languages and themes, deliberate mistakes, captures, teaching, review, button and LED cleanup. Test the installer-to-board transfer and login with each provider on a real paired board. External source text, existing records, upstream menus and some low-level diagnostic messages may remain in their original language. No claim of exhaustive visual coverage, USB installation or physical RC3 acceptance.

## 1.0.0-rc.2 testing prerelease

[Setup and screenshots](../smart-go/desktop/QUICKSTART.md) · [Candidate files](https://github.com/pedante/IZIS-Open/releases/tag/v1.0.0-rc.2)

The upgrade-compatible debug signer and package are unchanged. Version code is 19. No LED, sensor, serial or physical synchronization changes. The operator confirmed successful connection and operation from Windows to a physical IZIS after working around installer issues. The records below for RC1 are historical.

### RC2 physical Windows report

The extracted launcher reported `'se' is not recognized`. Running `py -3.13 -X utf8 guided.py` worked. The operator also reported difficulty entering the board IP with port 5555. The successful session establishes a working Windows-to-board baseline. It does not certify the BAT launcher, an unattended install, or any of the individual hardware checks below.

### RC2 checks

- **Linux x86-64** — Fresh Setup extraction, KataGo test move, existing-install check, repair in Chinese, startup registration and removal in disposable XDG configuration, uninstall and reinstall. SHA-256 matched for the certificate, private key, pairing JSON and engine configuration before and after the lifecycle. Google Platform Tools 37.0.3 downloaded and ran from the private directory. Both OS archives matched Google's stable repository metadata before SHA-256 pinning. Interrupted download, board address change, multiple targets, refusal and signature failures used test doubles.
- **[Hosted Windows x64](https://github.com/pedante/IZIS-Open/actions/runs/49184523042)** — Source checkout, install and update in a fresh Unicode path, ACL check, startup entry, removal and reinstall, authenticated KataGo startup. No physical IZIS, interactive desktop approval, actual sign-in, missing Python or Git bootstrap, or complete ZIP run on Windows.
- **Automated** — 129 desktop tests passed, one live probe skipped in the local suite. JVM 62 passed, three skipped. Android lint reported zero errors and 78 warnings. Both ZIPs passed integrity, internal guide links and payload checks. APK manifest, signer and SHA-256 verified.
- **API 25 emulator** — Installed RC1 then updated in place to the signed RC2. Real desktop approval, matching codes, Android confirmation, on-demand startup and saved pairing after app restart. Used the private address fallback across the emulator network. Loopback tests covered old and new discovery replies, two computers and the browser setup certificate. The initial single-packet discovery fixture missed the legacy response. It passed after processing both probes. One standalone sensor simulation timed out in the full run and passed in isolation.
- **Simulated board** — Real KataGo analysis, reply placement, captures, correction, stale and duplicate handling, reconnect and history retention passed. The two paired service scenarios passed. The standalone Android TLS test initially stopped refreshing observations while waiting for the opponent. Its simulated position expired after 30 seconds. The retry fixture reports the unchanged grid while waiting, as the real service does. The isolated rerun passed, including bad pin and token rejection, a real opponent move, analysis and saving. The production expiry limit is unchanged.
- **Still needed** — Physical M339 gameplay and hardware recovery, a clean Windows ZIP install and separate pairing, reconnect and identity checks, reboot with actual sign-in, live provider accounts, and real Wi-Fi address changes. No USB installation claim. Do not treat the RC1 physical test records below as RC2 results.

### Pairing review

The existing TLS listener answers version 1 discovery for existing boards and version 2 with a host label and public certificate digest. Discovery is untrusted. The client can contact only the pairing endpoint using this provisional pin, with no saved bearer credential. A saved profile always uses its stored pin for control, including at a newly discovered address.

For a fresh request the client commits SHA-256 of the UTF-8 string `IZIS2:<certificate SHA-256>:<client nonce>` before receiving a random server challenge. All three values are 32 bytes encoded as lowercase hex. The client reveals its nonce within ten seconds. The server verifies the commitment once and both compute SHA-256 of the same string with `:<challenge>` appended. Both display the first 48 bits modulo 100,000,000 padded to eight digits. The random client nonce represents this requesting session. There is no permanent client certificate. One request at a time, at most one start per ten seconds. A new request cannot reuse a challenge. The desktop has 60 seconds to approve and returns the existing bearer only over the pinned TLS response. Android requires explicit comparison before saving using the existing Keystore-backed store. Forgetting deletes that board’s local entry. It does not revoke copies of the shared profile token. Keep profile backups private.

This is a new application protocol and has not had an independent cryptographic review. Compare both displays on first use and after any intentional identity change. Do not approve unsolicited requests.

## RC1 historical acceptance

## Guided installer review

The RC1 Setup ZIP was tested as a local review build. [Player instructions](../smart-go/desktop/QUICKSTART.md) · [中文测试记录](zh-CN/DEVELOP.md#引导安装测试)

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
