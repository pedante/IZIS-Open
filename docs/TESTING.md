# Testing IZIS Open

[Build environment](../smart-go/README.md#build-and-test) · [中文开发指南](zh-CN/DEVELOP.md) · [Release checks](RELEASE.md)

## Routine development

Run the checks relevant to the change. These do not need a board or paid account.

| Working directory | Command | Coverage |
| --- | --- | --- |
| `smart-go/` | `./gradlew :app:testDebugUnitTest` | [JVM tests](../smart-go/app/src/test/java/cn/izis/izisbridge/) for rules, captures, SGF trees and encoding, LEDs, observations, provider validation and temporary HTTPS setup. |
| `smart-go/` | `python3 check_translations.py` and `./gradlew :app:lintDebug` | Matching English and Simplified Chinese keys and placeholders, Android diagnostics. Check both layouts on screen after UI changes. |
| `smart-go/desktop/` | `python -m pytest -q tests` | [Desktop tests](../smart-go/desktop/tests/) in the prepared Companion environment with pytest. Covers control leases, pairing, replay, engine integration, synchronization, installer, updates and profile handling. Some tests need loopback sockets and OpenSSL. |
| Repository root | [Run the wire simulator](../smart-go/README.md#run-the-wire-simulator) | Manual TCP and WebSocket framing, fragmented packets, responses and reconnect. Keep the CLI isolated from real hardware. |

## Opt-in fixtures

- The JVM tests skip external games unless given `IZIS_ELF_TEST_FILE` or `IZIS_JAPANESE_SGF_TEST_FILE`. Use lawfully obtained local fixtures. `IZIS_READ19_TEST_FILE` enables a live provider check that can incur charges. Keep it unset for normal runs.
- On a **disposable API 25 emulator**, build and install matching app and instrumentation APKs per the developer guide. Run `adb -s SERIAL shell am instrument -w cn.izis.local.smartgo.dev.test/androidx.test.runner.AndroidJUnitRunner`. [Device tests](../smart-go/app/src/androidTest/java/cn/izis/izisbridge/) exercise persistence, UI, Keystore, mocked serial traffic and service lifecycle. Some write or replace test data. Study archives, screen capture, upgrade phases, paired desktop and [provider transfer](RELEASE.md#installer-transfer-check-after-publication) require their specific files or arguments. See the assumptions in each test.
- The Linux virtual match uses [service_virtual_proof.py](../smart-go/desktop/tests/service_virtual_proof.py) with a real local engine and simulated observations. The XDG startup check skips Windows. Use `SMART_GO_PROBE=1` only with an isolated running installation as in the [Windows workflow](../.github/workflows/desktop.yml).

For Library changes, check saved positions, handicap setup, a pass and variation, plus an online entry without a local SGF. Switch layouts on page two and reopen the app. Check the selected layout and cached thumbnails after restart.

## Release acceptance

Test the exact APK and both ZIPs, including clean setup, update, repair and data retention. Record platform, version, skips and failures. Check optional provider accounts only with consent. The M339 checks need an operator, real stones, buttons and visual inspection. Run the light test only with explicit `physicalLights` opt-in. Mock traffic or an acknowledgement cannot establish visible output or stock app handoff. Follow the [physical checklist](RELEASE.md#physical-release-gates).
