# Developing IZIS Open Go

[简体中文](../docs/zh-CN/DEVELOP.md) · [Player guide](MANUAL.md) · [Documentation index](../docs/README.md)

## Find the code

| Concern | Where to start |
| --- | --- |
| Android screens | `MainActivity.kt` builds the native views. `StudyUi.kt` builds Library, study and review. `GoBoardView.kt` draws a position and handles point selection. |
| Board connection and ownership | `TrainingService.kt` owns the session and selected provider. `BoardServiceClient.java`, `BoardHardware.kt`, `PhysicalPosition.kt` and `LedController.kt` handle Binder, snapshots, reconciliation and acknowledged LED updates. |
| Game and study data | `GoGame` stores live cloud matches, `GameStore` writes private atomic files, `StudyGame` replays SGF trees, `StudyReview` manages branches and drafts, `StudyLibrary` and `HistoricalIndex` hold overlays and source metadata. |
| Companion | `desktop/izis_katrain/launch.py` starts paired TLS, KaTrain and the selected engine. `control.py` handles requests and match state, `physical.py` consumes Android observations, and `play.py` schedules AI and teaching searches. Study jobs can run without taking over a match. |

The companion owns a Local Computer match. Android owns the physical I/O. For direct cloud play Android also owns the rules and game state. See [hardware architecture and safeguards](../hardware/README.md) before touching either path.

## Build and test

Use JDK 25, Android SDK Platform 37, Build Tools 36.0.0 and platform-tools. Set `JAVA_HOME` and `ANDROID_HOME` for your installation. From `smart-go/`:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug
adb devices -l
```

Debug outputs are under `app/build/outputs/apk/`. The board app uses application ID `cn.izis.local.smartgo.dev` and supports API 25. For an in-place installation use the original signing certificate and `adb -s SERIAL install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk` after closing board apps. A development key that differs from the original cannot update a user's build. Keep the existing app and credentials in place when a signature check fails.

Run instrumentation on a disposable emulator with matching app and test APKs. Use `adb -s SERIAL shell am instrument -w cn.izis.local.smartgo.dev.test/androidx.test.runner.AndroidJUnitRunner`. Tests that need a fixture disclose it or skip. The optional `-e screens true` captures the app's own views. Mock serial and real paired KataGo tests exercise a software boundary. Record physical placement, light visibility and handoff separately. [Testing and optional fixtures](../docs/TESTING.md) · [Release checks](../docs/RELEASE.md)

From `smart-go/desktop/` after desktop setup:

```sh
.venv/bin/python -m pip install pytest
.venv/bin/python -m pytest -q tests
# Linux, optional real engine integration with test observations
xvfb-run -a .venv/bin/python -u tests/service_virtual_proof.py
```

## Run the wire simulator

Use a separate virtual environment from the repository root:

```sh
python3 -m venv .venv
.venv/bin/python -m pip install 'websockets==17.4'
.venv/bin/python hardware/simulator/izis_simulator_bridge.py
```

Open [the simulator](../hardware/simulator/izis_simulator.html), click **Connect**, and run `.venv/bin/python hardware/simulator/izis_cmd_test.py` in another terminal. Use **00** for STA and **M** for manual commands. The simulator is useful for parsing frames and routing responses. The bridge listens on TCP 5000 (all interfaces) and WebSocket 8080 (loopback). Use a controlled network. The simulator CLI includes commands outside the Android app's allowlist and should stay off live hardware during routine development. [Wire reference](../hardware/protocol-reference.md)

## Data and provider notes

The SGF parser preserves stored properties and replays setup stones and passes. Review accepts square boards from 2×2 to 25×25, physical review only 9×9, 13×13 and 19×19. Engines can reject sizes or rules. Review defaults to Japanese rules for analysis if the source omits rules. Setup edits start a new analysis history segment. [Library sources and archive limits](../docs/SOURCES.md)

Read19 accepts a console analysis key or its KaTrain WebSocket URL. The URL-only setup has no usage check. Kifubara accepts the account's personal WebSocket URL, and the hosted SGF upload is a separate action. [Read19 developer documentation](https://read19.com/en/developers) · [Kifubara remote engine](https://kifubara.app/katrain) · [Kifubara upload API](https://kifubara.app/docs/import)

Keep Android Keystore and production `FLAG_SECURE` in place. Never commit a user's profile, signing files, manufacturer binaries, credentials, downloaded models or private SGFs. For a debug build, `adb -s SERIAL exec-out run-as cn.izis.local.smartgo.dev cat files/lighting-diagnostics.txt` can distinguish Binder completion, MCU ACK, and unbind. Start with the [technical reference](../hardware/protocol-reference.md#current-app-limits) when diagnosing timeout behavior.

## Security and upgrades

- Discovery on UDP 8767 is advisory. TCP 8767 listens on all interfaces with TLS. Restrict both to a trusted LAN. Never forward them or ADB. Compare all eight digits on both devices and reject unsolicited prompts. Reconnection checks the stored certificate even after an address change.
- Pairing commits to the server certificate digest and a fresh client nonce before the server issues a random challenge. It verifies the reveal once within ten seconds and requires desktop approval within a minute. Android asks for confirmation before saving. See the [protocol details](https://github.com/pedante/IZIS-Open/blob/88f5601/docs/RELEASE.md#pairing-review). This protocol has had AI-assisted review only. Obtain independent cryptographic review before relying on it in higher-risk settings.
- Controls use a shared bearer per desktop profile. Recent request IDs, revisions and controller leases protect against accidental repeats. Anyone with the bearer can issue new requests. Forgetting a board does not revoke copies. If exposed, stop Companion, protect the games, retire the compromised profile identity and re-pair every board with a fresh identity.
- Desktop profile files contain secrets in plaintext. Keep them private and encrypt backups. The temporary setup URL grants access. Never share it or the QR. Check the full one-use certificate fingerprint before submitting. The installer also checks the paired computer fingerprint. This identifies the configured computer to the installer and does not authenticate the browser. The page closes after a successful save, cancellation or five minutes.
- The [installer](desktop/manage.py) checks KaTrain's revision and tracked files, hashes the standard model and downloaded KataGo archive, and reuses an existing engine. Platform tools and the optional model have download pins. Use a private, trusted directory. Existing executables, package managers and transitive Python dependencies are outside those hash checks.
- RC3 is a debuggable, [debug-signed build](https://developer.android.com/studio/publish/app-signing). Protect the original keystore like a release key. Authorized ADB access can expose app-private data. The default debug keystore password is public and the key may be shared across local projects. This signing setup is unsuitable for normal store distribution. A replacement debug key breaks in-place updates on API 25. Never uninstall to bypass a mismatch. Decide the distribution and migration policy before stable 1.0.
- The [updater](desktop/board.py) checks the exact new APK digest, including its signing block. It verifies the signer when apksigner is available. Guided upgrades without apksigner recognize known installed APK hashes. Verify the signed candidate and update pins before [packaging](../docs/RELEASE.md#preparing-a-candidate). Review [license notices](../docs/NOTICES.md).

### Release signing

Keep `:app:assembleDebug` for development. For distribution, supply the approved persistent signing identity from a private keystore outside the checkout. Back it up encrypted with the alias and store the password separately. In a private build session set `IZIS_RELEASE_STORE` (absolute path), `IZIS_RELEASE_ALIAS` and `IZIS_RELEASE_STORE_PASSWORD` through your secret manager. Set `IZIS_RELEASE_KEY_PASSWORD` only if different. Avoid shell history, build logs and shared runners.

From `smart-go/` with the SDK build tools on PATH run

```sh
./gradlew --no-daemon --no-configuration-cache :app:assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
apksigner verify --min-sdk-version 25 --verbose --print-certs "$apk"
aapt dump badging "$apk"
```

Check the certificate SHA-256 against the approved signer, the package and version against the intended release, and the absence of `application-debuggable`. End the private session. Production signing has no debug fallback. Changing the signing certificate blocks RC3 updates on Android 7.1. Stop before distribution if it differs. Uninstalling removes private games, settings and device-bound credentials. Exported SGFs cannot restore all app state. A new signer also requires a migration decision and installer pin review.
