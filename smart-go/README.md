# Smart Go 0.4.0

Smart Go runs on the IZIS touchscreen. For **Local Computer** games it sends board observations over paired TLS to the desktop companion. The companion keeps game history and runs a local KataGo process. Read19 and experimental Kifubara can connect directly for KataGo games. The Android app talks to the installed IZIS launcher for sensors, buttons and LEDs.

## Build and install Android

Use JDK 25, Android SDK Platform 37, Build Tools 36.0.0 and platform-tools. Set `JAVA_HOME` and `ANDROID_HOME` to your installations. From `smart-go/`:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb devices -l
SERIAL='YOUR_BOARD_ADB_SERIAL'
adb -s "$SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$SERIAL" shell am start -n cn.izis.local.smartgo.dev/cn.izis.izisbridge.MainActivity
```

The APK supports API 25, version code 9 and application ID `cn.izis.local.smartgo.dev`. The stock launcher must be enabled. Use the board's existing authorized ADB connection on a trusted LAN (if enabled on the board, `adb connect BOARD_IP:5555`) or sideload from USB storage and open **Smart Go 0.4.0**. An in-place upgrade requires the original APK signing key. If signers differ, stop and preserve the installed app and its games, pairing and credentials. On an existing development workstation, use its original debug signing configuration.

## Run the desktop companion

The tested setup is Linux x86-64, Python 3.13, a desktop display and OpenSSL on PATH. From `smart-go/desktop/` on a fresh checkout:

```sh
git clone https://github.com/sanderland/katrain.git vendor/katrain
git -C vendor/katrain checkout f4981cf905cece90085ce4e3967415d0c16d525f
python3.13 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt

mkdir -p runtime/katago
curl -fL https://github.com/lightvector/KataGo/releases/download/v1.18.1/katago-v1.18.1-eigen-linux-x64.zip -o runtime/katago.zip
echo '993b642601e806037003d11e43775e7b4fc65281aed9b9469b7122f18fc16811  runtime/katago.zip' | sha256sum -c -
.venv/bin/python -m zipfile -e runtime/katago.zip runtime/katago
chmod +x runtime/katago/katago
(cd runtime/katago && ./katago --appimage-extract)
runtime/katago/squashfs-root/AppRun version

.venv/bin/python -m izis_katrain.launch --size 9 --control-port 8767 --runtime runtime/local-9
```

The first local launch downloads and verifies the official 99 MB Human SL model, then caches it under `runtime/katago/`. Subsequent launches use the verified cache. In **New Game → Ranked opponent**, choose a preset or enter a rank from 20k through 9d. KaTrain uses its calibrated strategy from 15k through 4d. KataGo ranked games and KaTrain ranks outside that range use Human SL. The standard network still handles analysis and teaching. [Human SL release](https://github.com/lightvector/KataGo/releases/tag/v1.15.0) · [Model license and notice](desktop/HUMAN-SL-LICENSE.txt)

Keep using your existing launch command and runtime to retain desktop pairing and saved games. If you use another compatible KataGo executable, pass `--katago /path/to/katago`. Keep the runtime, certificate, and provider credentials private.

## Connect and play

1. Save and exit any stock board game. Clear the grid. Keep the board and computer on the same trusted LAN and allow TCP 8767 to the desktop from the board. Discovery also uses UDP 8767 and is optional.
2. On IZIS, open **Settings → Configure via phone**. Scan the QR on the board, or open the displayed HTTPS URL in a computer browser on the same network. For local pairing, copy the four values from **Android pairing** in the desktop companion. Submit the form, then choose **Test provider connection** on IZIS. Manual settings are available on the board.
3. Choose **Match → New Game**. Select KataGo or KaTrain, then choose the provider, size, color, and strength. Play each indicated opponent stone and remove captured stones as directed. KaTrain teaching pauses an attempted move for correction or **Keep my move**.
4. To stop, save or finish the game and use **Back → Exit**. Wait for the board to go dark and the hardware session to release before opening a stock board app. Close the desktop window after the board has released its session.

If discovery fails, enter the computer's IP manually. For TLS failures check the host/port, fingerprint and pairing key against the same desktop runtime. For stale sensors, check the stock launcher service and close competing board apps. For unconfirmed lighting cleanup, pause the handoff and inspect the board. On a debug build read `adb -s "$SERIAL" exec-out run-as cn.izis.local.smartgo.dev cat files/lighting-diagnostics.txt`. The expected shutdown trace includes `RGC`, `ALC` and local unbind.

## Cloud configuration

- **Read19** — Create a `kg_live_` analysis key in the Read19 account console. Paste it in **Settings → Configure Read19 credential**. The app uses it as a bearer credential for analysis and usage. The account-generated KaTrain WSS URL is also accepted for analysis. URL-only setup has no usage check. The desktop pairing key authenticates to your computer over pinned TLS and comes from the **Android pairing** popup. The fingerprint identifies the computer’s certificate. [Read19 developer documentation](https://read19.com/en/developers)
- **Kifubara · Experimental — Not tested** — Paste the personal WSS URL from your Kifubara account into Settings. Direct cloud connections offer KataGo search strength settings. Use the local companion for ranked opponents and KaTrain teaching. [Kifubara documentation](https://kifubara.app/katrain)
- **Phone setup** — The QR carries only a temporary HTTPS URL. The setup page saves one provider per session and closes after success, cancellation, or five minutes. A browser may warn about the board’s self-signed certificate. Compare its SHA-256 fingerprint with the board before proceeding. If your browser cannot display it, use a computer browser that can, or configure manually on the board. Manual and browser setup both save through Android Keystore.
- **Analysis** — Fast, Balanced, and Deep request at most 64, 160, and 400 visits per position. The default is **On demand**. Higher visits and **After each move** can consume a cloud allowance much faster. Provider analysis units follow the provider’s accounting. AI turns and teaching may request analysis needed for play.

## Test without hardware

Use the [browser simulator and TCP/WebSocket bridge](../hardware/README.md#simulator-and-bridge) to try wire commands. Android instrumentation uses a mock manufacturer service. The desktop uses a separate synthetic full-grid fixture to check the paired TLS path with local KaTrain/KataGo. From `smart-go/desktop/` after setup:

```sh
.venv/bin/python -m pip install pytest
.venv/bin/python -m pytest -q tests
# Optional Linux integration check with Xvfb and a configured KataGo executable
xvfb-run -a .venv/bin/python -u tests/service_virtual_proof.py
```

## Physical acceptance on the IZIS board

1. Save and exit the manufacturer app. Install with `adb install -r PATH_TO_APK` or use the board’s installer. Open Smart Go and confirm saved records and settings are still visible. Start the updated local companion and test the paired connection. Check **Configure via phone**, then check manual entry. Verify Read19 with your key and, if available, Kifubara with a personal URL. Use one test analysis for each cloud connection you want to validate.
2. Start a 9×9 KataGo game as White. Place the indicated black stone and check that the app waits for the exact sensor placement. Make a capture and confirm the next turn waits until all required placements or removals are complete. Repeat startup on 13×13 and 19×19 and verify the playing region and coordinates.
3. Start a KaTrain teaching game with a low threshold. Make a move that drops the score estimate. Check for the tone, point loss, and **Try another move**. Confirm the opponent waits. Lift the flagged stone and play an improving move. Check that only the correction enters the game. Trigger another mistake and use **Keep my move** with the original stone in place. Check that the opponent then plays exactly once.
4. With the board synchronized, hold White for four red suggestions, tap White for blue policy, tap Black for searched quality, and hold Black for ownership. Check that switching replaces the overlay, repeating hides it, and completing a move clears it. Open **Winrate / score estimate** without changing the position. Check separate Black and White values, including while playing White. With **After each move** enabled, confirm the cache fills without turning on lights.
5. Compare Night, Normal, and Daylight on the same overlay. Daylight should be brighter than Normal. Clear the overlay, exit Smart Go, and wait for the LEDs to go dark. Reopen the manufacturer app and verify its sensors and lights respond normally.

## Quick acceptance for the two setup corrections

1. Start the updated desktop companion normally and let the first launch finish. Restart offline and start a local **Ranked opponent → 16 kyu** game. The opponent should play without a model prompt or path. Try a custom 20k or 9d rank if desired.
2. On IZIS, open **Settings → Configure via phone**. Scan its QR, verify the browser certificate fingerprint against the board, and save one provider. Check the success page, the return to Settings, and **Test provider connection**. Open a second session, tap **Cancel**, and confirm its URL no longer opens.
