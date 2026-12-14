# Install IZIS Open and play your first game

[简体中文](../../docs/zh-CN/INSTALL.md) · [Download Setup for Windows and Linux](https://github.com/pedante/IZIS-Open/releases/download/v1.0.0-rc.4/IZIS-Open-Setup-1.0.0-rc.4.zip)

## One-time migration

**RC3 and earlier have a different signature.** Android 7.1 cannot update them in place. Setup stops before changing the board. Leave the old app installed until you are ready to lose anything you cannot restore.

1. Choose **Save and leave**. Finish any board-only or cloud game you need to resume. In **Library → Game details → Export SGF**, export each important game, including annotated study records. Copy the files off the board and open them to verify moves, comments and branches. SGFs restore review positions, not live matches.
2. Record your settings, favorites, custom titles and study progress manually. Keep original import files. Close Companion and privately back up the entire computer `runtime` folder and any custom profiles. Keep that folder in place when extracting RC4. Choose **2 · Update** on the computer.
3. **Only after checking your backups**, manually uninstall the old IZIS Open Go app in Android Settings → Apps. This erases its private data. Leave the original IZIS launcher and manufacturer apps installed. Rerun Setup and choose **3 → 2** for the board.
4. Pair again with the same Companion profile. In **Library → My Games → Sources**, choose **Refresh desktop games**. Check **Unfinished Games** for matches saved by that computer. Re-import other SGFs from Sources, restore preferences and favorites manually, and re-enter Read19 and Kifubara credentials. Board-only study progress and unsaved drafts do not transfer automatically.

For future production-signed updates keep the app installed, back up your data and choose **2 · Update**. Stop if the certificate changes unexpectedly.

## First installation

1. Extract the entire Setup ZIP to a private folder you can keep. On **Windows x64**, double-click **INSTALL-WINDOWS.bat**. On **Linux x86-64**, open a terminal there and run `bash install-linux.sh`.
2. Choose English, then **1 · Install**. Accept the computer setup and wait for KataGo to play its test move. Say **yes** to automatic startup if you want Companion to wait for the board whenever you sign in.
3. Save and close any game on your UniWin M339. Choose to install the board app. Let setup download Google's installation tool if needed. Confirm the model and device before saying yes. Keep the original launcher. If setup can't reach your board, choose **Help** or **Finish later**.

Setup marks completed steps and shows download sizes when known. Git counts objects. If the board is missing, choose **2** and enter `192.168.0.37` or `192.168.0.37:5555` with your own private address. Enter leaves the address blank for automatic detection. Setup remembers a successful address.

![Linux installer in a test folder](screens/installer.png)

## Choose a language

Open **Settings → Language** on the board. Choose **System default**, **English** or **简体中文**. If the menus are in Chinese, open **设置 → 语言**. The app remembers your choice. Unsupported system languages use English. The computer uses the language you choose in setup. Existing KaTrain profiles keep their own preference.

<img src="screens/en-dark-home.png" width="214" alt="English home in dark mode"> <img src="screens/en-light-settings.png" width="214" alt="Language under Settings"> <img src="screens/en-light-connections.png" width="214" alt="English Connections">

## Connect to play

1. Start Companion and leave it open. Later, use **run.bat** or **./run.sh**. Connect both devices to the same trusted Wi-Fi.
2. Open **IZIS Open Go → Connections → Find my computer**. Select your computer. Compare **all eight digits**. If they match, choose **Yes** on your computer, then **Numbers match · Connect** on the board. Reject unexpected requests or different numbers. You never need to type the code.
3. Wait for **Connected**. Clear the board. Choose **New Game → Local Computer → KataGo → 9×9 → Start game**. Play in the center. Place the computer's replies at the indicated points.

<img src="screens/en-dark-setup.png" width="214" alt="Game setup"> <img src="screens/computers.png" width="214" alt="Select the computer"> <img src="screens/code.png" width="214" alt="Compare the request"> <img src="screens/status.png" width="214" alt="Connected to the computer">

![Matching computer request](screens/approval.png)

Home, Settings, Connections and game setup show RC3 on the 480 × 854 API 25 emulator. The Linux installer and pairing examples are from earlier tests. Your computer name and code will differ. The emulator used **Find by address** because its virtual network blocked broadcasts.

**Installation puts the app on the board. Pairing lets the app ask your computer for moves.** Normal play needs only Companion and the board app. The computer starts KataGo on demand. Leave the installer closed.

## Online AI is optional

At the end of installation, choose Read19, Kifubara, both or **4 · Skip**. On a new board, skip, pair your computer first and return to **3 → 4**. For direct setup open **Connections → Advanced setup → Configure via phone → Advanced details** on the paired board. Enter its temporary HTTPS link in the installer. Compare every SHA-256 digit on both screens. Cancel if different. Confirm replacement only if you intend it, then paste the credential at the hidden prompt. Open a new session for the second service. If verification fails, retry with a new link or skip.

Local KataGo needs no online account. [Read19](https://read19.com/en/developers) and [Kifubara](https://kifubara.app/katrain) use personal accounts and may charge for analysis. Open **Connections → Connect to Read19** or **Connect to Kifubara**. Scan the temporary QR code or open the link under **Advanced details** on your computer. If your browser warns you, compare its certificate fingerprint with the board's Advanced details before continuing. If you cannot check, close the page and use **Advanced setup** on the board.

Sign in on the provider's own site. Paste your Read19 `kg_live_` analysis key or [complete KaTrain WSS URL](https://read19.com/en/guides/katrain-cloud-engine), or your personal Kifubara WSS URL, into the matching section of the board's private page. Never enter your account password there. Save one provider per session. The page closes after saving or five minutes. Choose **Test connection** when offered, or **Manage connection → Test connection** later. A successful save confirms storage only. If a connection fails, check the account and allowance, then retry. URL-only Read19 connections don't include usage checks. Positions go directly to the chosen provider.

Keep the temporary link and QR private. Anyone on the same subnet with the link may change settings while the page is open. Forgetting a computer on the board does not invalidate other copies of its pairing key. If the key leaks, stop Companion and replace the pairing identity before reconnecting.

## Troubleshooting

- **Board missing during installation** — Android Settings → Wi-Fi → tap the connected network → IP address. Choose **Help** and enter just that address. Menu names vary by firmware. Approve only your own computer if Android asks. Wait for the board to respond before retrying an interrupted install. For a known older test build follow the migration steps above. Stop for any unexpected signature warning.
- **No installation access** — Only authorized network ADB was verified on the M339 in earlier testing. USB debugging and automatic discovery of an unconfigured M339 are unverified. Setup checks attached devices and your last successful private address, without sweeping the network. The usual installation port is 5555. If your board does not already allow installation, ask the supplier for its supported installation method. Never enable debugging just to play.
- **Computer missing during play** — Wake it, start Companion and press **Retry**. Avoid guest Wi-Fi. Allow Companion only on trusted private networks (TCP and UDP 8767). Never forward these ports. If broadcasts are blocked, use **Advanced setup** in the search dialog to find a computer by its private address.
- **Identity changed** — Stop and check which computer you selected. Restore its original profile if possible. Only if the change is expected, pair again and compare both displays. Check your resumed position before replaying a move after a network failure.
- **Repair or change settings** — Choose **3**, then **1** to repair Companion, **2** to finish board installation, **3** to change startup or **4** to configure online AI. Use the same folder. Keep `.izis-setup.log` private.
- **Missing tools** — Windows can offer per-user installations. Otherwise install [Python 3.13 x64 with Launcher and Tk](https://www.python.org/downloads/windows/) and [Git for Windows with OpenSSL](https://gitforwindows.org/). Linux needs a graphical session, Git, curl, OpenSSL, util-linux and Python 3.13 with venv and Tk or uv. Setup can download [Google Platform Tools](https://developer.android.com/tools/releases/platform-tools/) into this folder with permission.
- **Uninstall** — Choose **4** to remove the managed computer environment and startup entry. Games, pairing, downloaded files and board app remain. Android removal deletes private app data. Export games and secure your credentials first. SGF exports cannot restore live sessions.

## Advanced installation

The Setup ZIP contains the same files as the companion ZIP plus the signed APK and its checksum. Check the external SHA256SUMS against your download before running it. For separate downloads put the exact matching APK beside the scripts. The installer checks the KaTrain revision and standard model, verifies the official [KataGo 1.18.1 CPU archive](https://github.com/lightvector/KataGo/releases/tag/v1.18.1) on download and requests a real 9×9 move. No dedicated GPU is needed.

- Manual desktop setup uses `bash install.sh` or `install.bat`. Add `--autostart` for login startup. View pairing details privately with `./run.sh --pair` or `run.bat --pair`.
- For manual ADB setup put adb on PATH and run `.venv/bin/python board.py` or `.venv\Scripts\python.exe board.py` after desktop setup. Options include `--check` for the APK alone, `--apk "path"` and `--serial SERIAL`. This advanced path relies on you to identify the correct target. Android enforces signing compatibility for in-place installs. Both paths precheck known installed builds or use Android SDK apksigner if available. Both check the exact new APK and read back its version and bytes.

## Optional setup

- **Optional Human SL.** Stop the companion. On Linux run `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`. On Windows run `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`. This fetches and verifies the approximately 99 MB model for Human-like and Historical Pro. Restart afterward. [Model notice](HUMAN-SL-LICENSE.txt)
- **Custom profile.** Set `IZIS_RUNTIME` for install and launch. The default is `runtime/local-9`. An existing `runtime/session` with configuration is reused when the default is missing. Keep automatic startup off for a custom profile unless the variable is present at login.

[Build and diagnostic details](../README.md) · [Project documentation](../../docs/README.md)
