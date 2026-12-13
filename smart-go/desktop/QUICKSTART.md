# Install IZIS Open and play your first game

[简体中文](../../docs/zh-CN/INSTALL.md) · [Player guide](../MANUAL.md)

**For reviewers with the Setup ZIP.** The new installer is still being tested. The older [public downloads](https://github.com/pedante/IZIS-Open/releases) use the Smart Go name and their own instructions. Keep each release's files together.

## Start here

1. Extract the **whole Setup ZIP** to a private folder you can keep. Stay online. Save and close any games on the board. Leave the original launcher installed.
2. **Windows x64** · Double-click **INSTALL-WINDOWS.bat**. **Linux x86-64** · Open a terminal in the folder and type `bash install-linux.sh`. Use your normal account.
3. Choose **1**. If prompted, follow [setup help](#if-setup-asks-for-something). Wait for **Computer ready**. Answer **y** if you want the companion to start at login.
4. Connect your M339 by USB if it supports debugging. Unlock it, approve only your computer and press Enter. For an already authorized network connection, enter the board's address and port instead. Check the displayed model and device number. Type **INSTALL** only for your own board. Wait for **Board installation verified**.
5. Choose **y** to start the companion. Keep that window private and open while you pair.

**No board today?** Press **S** at the connection prompt. The computer is ready even if the board step cannot finish. Use the same installer later and choose **3**. For just the computer choose **2**. **4** updates from a new ZIP and **5** exits.

## First connection and first game

1. Keep the companion running and the computer awake. Connect both devices to the same trusted LAN. In the board app choose **New Game → Set up Local Computer** or **Connections → Configure connections**, then the local provider. For manual pairing enter the computer address, port (usually 8767), certificate fingerprint and pairing key.
2. **Find local computer** uses a UDP broadcast on port 8767. It works when the companion is listening on a reachable local network. Discovery finds addresses. Compare the fingerprint directly with the computer before entering its pairing key. An interactive terminal displays the pairing details, and KaTrain also has an **Android pairing** window once open.
3. Save. On the board, **Connections → Test connection** checks the selected provider. For play, clear the grid and choose **New Game → 9×9 → Local Computer**, then **KataGo** or **KaTrain** and **Start game**. Wait for synchronization, then place the first stone when prompted. [Playing and scoring](../MANUAL.md#play-against-ai)

The run script starts a small listener. A supported, authenticated request from the board can then start KaTrain and warm up KataGo. Discovery alone doesn't launch it. If the listener is stopped, start it yourself before retrying. Once paired, the app tries the saved address first. On an ordinary retry it can search the LAN for the same certificate and key at a new address. A new identity requires verification and pairing. Use the on-screen wait indicator during cold startup.

## When do I need the computer?

KataGo is the Go engine. It searches positions and suggests moves. KaTrain is the desktop application that runs the engine, presents its results and adds ways to set opponent strength or style. IZIS Open Companion connects that setup to the electronic board. The computer does the search while the board handles the stones, lights and touchscreen. [KataGo](https://github.com/lightvector/KataGo) · [KaTrain](https://github.com/sanderland/katrain)

Start the companion for **Local Computer** matches and **Local KataGo** analysis. You can browse local SGFs, read saved analysis and revisit cached study positions without it. Read19 and experimental Kifubara connect directly from the board and require their own internet access and setup.

For daily play, open **run.bat** on Windows or run `./run.sh` on Linux if the companion isn't already running. Save and exit on the board first, then close KaTrain or press Ctrl+C in the waiting terminal. Disable login startup in your computer's startup settings if you prefer.

## Update, backup and removal

Save and exit on both devices. Privately back up the entire **runtime** folder and any external profiles, including saved games, configuration and pairing. Keep the previous signed APK. Extract the new Setup ZIP **over the existing program files** in the same folder. Preserve runtime and vendor. Run the installer and choose **4**. This uses the files you extracted. It does not fetch another release. If you only want the board update, choose **3**. To restore a backup, keep the current files separately and restore the backup to its original path before reinstalling.

- **Ordinary desktop removal:** `./uninstall.sh` or `uninstall.bat`. Removes the installer-owned virtual environment and this installation's login entry. Reinstall in the same folder to reuse your state.
- **Clean desktop removal:** add `--clean`. This may delete the managed `runtime/local-9` profile, pairing, matches and CPU engine. Review the list and keep a backup before typing **DELETE IZIS OPEN COMPANION**. External, unmarked and linked directories are retained.
- **Board removal:** use Android App info only if you intend to delete private app data. Export important games and store provider credentials separately first. SGF exports do not restore live matches, and copied encrypted preferences cannot restore Keystore secrets after removal. Keep the manufacturer launcher installed.

## If setup asks for something

- **Windows** · Use a private NTFS folder. If prompted, install [Python 3.13 x64 with the Python Launcher](https://www.python.org/downloads/windows/) for your account and [Git for Windows](https://gitforwindows.org/) with OpenSSL. Check that curl is available. Reopen the installer. Allow firewall access only on your trusted private network.
- **Linux** · Use a graphical desktop. Your software manager can provide Git, OpenSSL, curl, util-linux (flock) and Python 3.13 with venv, or uv for Python setup. Use Python 3.9 or later for the menu. The companion uses Python 3.13.
- **Platform-Tools** · These let your computer install the app. Follow the prompt to open [Google's download page](https://developer.android.com/tools/releases/platform-tools), review the terms and extract the **platform-tools** folder beside the installer. Press Enter. No system-wide installation is needed.
- **No board or unauthorized** · Check the data cable and authorization on the unlocked board. If several devices appear, choose the board by number or disconnect the others. Never enable network debugging just for pairing. The network option needs an already authorized private IPv4 address and port on a trusted LAN. If Android allows it, you can instead open the matching signed APK on the board from USB storage. Keep the original launcher enabled.
- **Interrupted or refused** · Allow up to 15 minutes for Android. If setup times out, wait until Android finishes before trying again. Rerun from the same folder. Restore damaged or incomplete pairing files together from backup. If the signature differs or an old build is unknown, **keep the installed app and its data**. Never uninstall to bypass a mismatch.

## Troubleshooting

| What you see | What to check |
| --- | --- |
| No computer found | Wake the computer and run the companion. Check that the devices are on the same trusted network. Guest Wi-Fi often blocks device-to-device access. Use **Manual pairing** with the correct address if broadcast fails. |
| Computer listed but unreachable | Local TCP 8767 carries paired TLS. UDP 8767 carries discovery. Allow both as needed on the private network and keep the firewall enabled. Don't forward these ports on your router. After a network change use **Retry connection** or **Search for computers**. |
| Certificate or pairing error | Compare the certificate fingerprint directly with the computer before accepting any change. Never share keys, LAN details or setup URLs in a screenshot or report. A failed move request may have reached the companion. Verify the resumed position before replaying it. |
| Need to enter credentials on a phone | Use **Connections → Configure connections → Configure via phone** and open the temporary address on the same network. Compare the board's HTTPS fingerprint before typing secrets. If you cannot verify it, enter the information on the board. The phone page saves one provider and expires. |
| Install failed or engine stays unavailable | Check prerequisites, disk space and network access. Rerun the installer with the companion closed. Preserve the existing profile and pairing. |

## Advanced installation

The Setup ZIP contains the same files as the companion ZIP plus the signed APK and its checksum. Check the external SHA256SUMS against your download before running it. For separate downloads put the exact matching APK beside the scripts. The installer checks the KaTrain revision and standard model, verifies the official [KataGo 1.18.1 CPU archive](https://github.com/lightvector/KataGo/releases/tag/v1.18.1) on download and requests a real 9×9 move. No dedicated GPU is needed.

- Manual desktop setup uses `bash install.sh` or `install.bat`. Add `--autostart` for login startup. View pairing details privately with `./run.sh --pair` or `run.bat --pair`.
- For manual ADB setup put adb on PATH and run `.venv/bin/python board.py` or `.venv\Scripts\python.exe board.py` after desktop setup. Options include `--check` for the APK alone, `--apk "path"` and `--serial SERIAL`. This advanced path relies on you to identify the correct target. Android enforces signing compatibility for in-place installs. The guided path also prechecks known installed builds or uses Android SDK apksigner if available. Both check the exact new APK and read back its version and bytes.

## Optional setup

- **Optional Human SL.** Stop the companion. On Linux run `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`. On Windows run `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`. This fetches and verifies the approximately 99 MB model for Human-like and Historical Pro. Restart afterward. [Model notice](HUMAN-SL-LICENSE.txt)
- **Custom profile.** Set `IZIS_RUNTIME` for install and launch. The default is `runtime/local-9`. An existing `runtime/session` with configuration is reused when the default is missing. Keep automatic startup off for a custom profile unless the variable is present at login.

[Build and diagnostic details](../README.md) · [Project documentation](../../docs/README.md)
