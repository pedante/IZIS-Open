# Install and use IZIS Open Companion

[简体中文](../../docs/zh-CN/INSTALL.md) · [Player guide](../MANUAL.md)

KataGo is the Go engine. It searches positions and suggests moves. KaTrain is the desktop application that runs the engine, presents its results and adds ways to set opponent strength or style. IZIS Open Companion connects that setup to the electronic board. The computer does the search while the board handles the stones, lights and touchscreen. [KataGo](https://github.com/lightvector/KataGo) · [KaTrain](https://github.com/sanderland/katrain)

Start the companion for **Local Computer** matches and **Local KataGo** analysis. You can browse local SGFs, read saved analysis and revisit cached study positions without it. Read19 and experimental Kifubara connect directly from the board and require their own internet access and setup.

## Get the files

Download the desktop ZIP, matching APK and checksum file from the same [GitHub release](https://github.com/pedante/IZIS-Open/releases). The published 0.9.2 RC uses the old Smart Go filenames and its own updater. The repository's current updater is pinned to the separate 1.0 candidate. Use the updater shipped in your ZIP. Extract the ZIP to a private folder and put the APK next to the scripts.

### Windows x64

Install [Python 3.13 with the Python launcher](https://www.python.org/downloads/windows/) and [Git for Windows](https://gitforwindows.org/) with OpenSSL. Make sure curl is available. Use a private NTFS folder under your own Windows account. Open Command Prompt there and run:

```bat
install.bat
run.bat
```

If Windows Firewall asks, allow Python on the private network where your board is. The Windows installation, startup, upgrade and removal checks used a hosted x64 VM. A Windows computer connected to a physical M339 over a LAN still needs a separate check. [Verification](../../docs/RELEASE.md)

### Linux x86-64

Use a graphical desktop with Git, OpenSSL, curl, flock (typically in util-linux), Python 3 and Python 3.13 with venv or uv. Open a terminal in the extracted folder as your normal user.

```sh
chmod +x install.sh run.sh uninstall.sh
./install.sh
./run.sh
```

On both platforms the installer downloads pinned KaTrain and the official KataGo 1.18.1 CPU engine, verifies the engine and model artifacts, then asks the engine for a move. Wait for **PASS** before starting. Internet access is needed for setup. Local play afterward uses your local network. The CPU engine needs no dedicated GPU. The companion's graphical window still needs a desktop session. [Pinned engine](https://github.com/lightvector/KataGo/releases/tag/v1.18.1)

## Install on IZIS

If the board allows it, open the signed APK from USB storage. Or use the matching `board.py` helper with [Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools) and `adb` on PATH. Use trusted USB or an already-authorized network ADB connection. The app does not require root or firmware changes.

1. Save and exit the old board app. Keep the manufacturer launcher installed and enabled.
2. Run `.venv/bin/python board.py` on Linux or `.venv\Scripts\python.exe board.py` on Windows. Use `--apk "path to APK"` to select the matching release file, `--check` to verify it only, or `--serial SERIAL` to choose among connected devices.
3. Check the displayed device and type **INSTALL**. The helper verifies the release file, installs in place and verifies the installed version and bytes. A slow install can take up to 15 minutes. If it times out, let Android finish before retrying. If the signer differs, keep the current install and data. Uninstalling to bypass the mismatch destroys private data and the app's Keystore access.

## First connection and first game

1. Keep the companion running and the computer awake. Connect both devices to the same trusted LAN. In the board app choose **New Game → Set up Local Computer** or **Connections → Configure connections**, then the local provider. For manual pairing enter the computer address, port (usually 8767), certificate fingerprint and pairing key.
2. **Find local computer** uses a UDP broadcast on port 8767. It works when the companion is listening on a reachable local network. The list identifies addresses, not trusted computers. Compare the fingerprint with the one shown on your computer. An interactive terminal displays the pairing details, and KaTrain also has an **Android pairing** window once open.
3. Save. On the board, **Connections → Test connection** checks the selected provider. For play, clear the grid and choose **New Game → 9×9 → Local Computer**, then **KataGo** or **KaTrain** and **Start game**. Wait for synchronization, then place the first stone when prompted. [Playing and scoring](../MANUAL.md#play-against-ai)

The run script starts a small listener. A supported, authenticated request from the board can then start KaTrain and warm up KataGo. Discovery alone doesn't launch it. If the listener is stopped, start it yourself before retrying. Once paired, the app tries the saved address first. On an ordinary retry it can search the LAN for the same certificate and key at a new address. A new identity requires verification and pairing. Use the on-screen wait indicator during cold startup.

## Daily use

Open the companion before Local Computer play, leave it running, and keep the computer awake. When done, save and exit on the board first, then close KaTrain or stop the waiting terminal with Ctrl+C. A stopped listener will not be available until you run it again.

## Optional setup

- **Start at login.** Rerun the install script with `--autostart`. Windows uses Startup Apps and Linux uses Startup Applications. Disable the entry there if you prefer manual startup. Use `./run.sh --pair` or `run.bat --pair` in a private terminal to see pairing details without starting play.
- **Optional Human SL.** Stop the companion. On Linux run `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`. On Windows run `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`. This fetches and verifies the approximately 99 MB model for Human-like and Historical Pro. Restart afterward. [Model notice](HUMAN-SL-LICENSE.txt)
- **Custom profile.** Set `IZIS_RUNTIME` for install and launch. The default is `runtime/local-9`. An existing `runtime/session` with configuration is reused when the default is missing. Keep automatic startup off for a custom profile unless the variable is present at login.

## Update, backup and removal

Stop play and exit both applications. Back up the entire private **runtime** folder and any external profile, including saved games, configuration and pairing. Keep the previous signed APK. Extract a new desktop ZIP over the program files in the same folder and rerun the installer. Preserve existing `runtime` and `vendor`. Use the release's matching APK and update it in place. To restore a desktop backup, preserve the current files separately and put the backup back at its original path before reinstalling.

- **Ordinary desktop removal:** `./uninstall.sh` or `uninstall.bat`. Removes the installer-owned virtual environment and this installation's login entry. Reinstall in the same folder to reuse your state.
- **Clean desktop removal:** add `--clean`. This may delete the managed `runtime/local-9` profile, pairing, matches and CPU engine. Review the list and keep a backup before typing **DELETE IZIS OPEN COMPANION**. External, unmarked and linked directories are retained.
- **Board removal:** use Android App info only if you intend to delete private app data. Export important games and store provider credentials separately first. SGF exports do not restore live matches, and copied encrypted preferences cannot restore Keystore secrets after removal. Keep the manufacturer launcher installed.

## Troubleshooting

| What you see | What to check |
| --- | --- |
| No computer found | Wake the computer and run the companion. Check that the devices are on the same trusted network. Guest Wi-Fi often blocks device-to-device access. Use **Manual pairing** with the correct address if broadcast fails. |
| Computer listed but unreachable | Local TCP 8767 carries paired TLS. UDP 8767 carries discovery. Allow both as needed on the private network and keep the firewall enabled. Don't forward these ports on your router. After a network change use **Retry connection** or **Search for computers**. |
| Certificate or pairing error | Compare the certificate fingerprint directly with the computer before accepting any change. Never share keys, LAN details or setup URLs in a screenshot or report. A failed move request may have reached the companion. Verify the resumed position before replaying it. |
| Need to enter credentials on a phone | Use **Connections → Configure connections → Configure via phone** and open the temporary address on the same network. Compare the board's HTTPS fingerprint before typing secrets. If you cannot verify it, enter the information on the board. The phone page saves one provider and expires. |
| Install failed or engine stays unavailable | Check prerequisites, disk space and network access. Rerun the installer with the companion closed. Preserve the existing profile and pairing. |

[Build and diagnostic details](../README.md) · [Project documentation](../../docs/README.md)
