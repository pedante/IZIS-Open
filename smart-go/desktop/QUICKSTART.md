# Install IZIS Open Companion and connect Local KataGo

[简体中文](../../docs/zh-CN/INSTALL.md)

Use a private folder on your own computer. Leave it in place after setup. Connect the IZIS and computer to the same trusted home network. Quit the stock Go game before opening IZIS Open Go. Keep the manufacturer launcher enabled.

## Get the files

Download the desktop ZIP, matching APK and SHA256SUMS from [GitHub Releases](https://github.com/pedante/IZIS-Open/releases). Extract the ZIP and put the APK next to the scripts. The previously published 0.9.2 RC uses the Smart Go filenames and its own updater. The source branch's current updater is pinned to its matching 1.0 release candidate build. For an older release, use the updater inside its ZIP.

## Linux x86-64

Use a graphical desktop with Git, OpenSSL, curl, flock, Python 3 and either Python 3.13 with venv or uv. For example on Debian 13 install git, openssl, curl, util-linux and python3.13-venv from your distribution. Run as your ordinary user.

```sh
./install.sh
./run.sh
```

If ZIP extraction lost executable permissions, run `chmod +x install.sh run.sh uninstall.sh` first. For automatic login startup use `./install.sh --autostart`. Disable IZIS Open Companion in Startup Applications to undo.

## Windows x64

Install [Python 3.13 with the Python launcher](https://www.python.org/downloads/windows/) and [Git for Windows](https://gitforwindows.org/) including OpenSSL. Windows also needs curl. Use a private NTFS folder, for example under your local user profile. Avoid public or synchronized folders. Open **Command Prompt** in that folder.

```bat
install.bat
run.bat
```

For startup at sign-in run `install.bat --autostart`. Disable IZIS Open Companion under Settings → Apps → Startup. If Windows Firewall prompts for Python, allow the companion on **Private** networks only. Keep the firewall on. If discovery is blocked, ask the computer administrator to allow inbound UDP and TCP 8767 only from your board or private subnet. Never forward these ports on a router.

## What setup does

The installer creates a private Python environment, fetches [KaTrain](https://github.com/sanderland/katrain/tree/f4981cf905cece90085ce4e3967415d0c16d525f) with its B10 model and downloads the official [KataGo 1.18.1](https://github.com/lightvector/KataGo/releases/tag/v1.18.1) Eigen CPU build. It checks hashes and asks the engine for a move. Wait for **PASS** before starting. CPU needs no special graphics drivers. GPU variants require matching hardware and drivers and are outside the tested setup. macOS needs a different engine package and login integration.

Repeat installation in the same folder to reuse downloads and pairing. A previous profile in runtime/session is reused when runtime/local-9 is absent. If you have a custom profile, set IZIS_RUNTIME to that folder for installation and every launch. Back it up first. Keep automatic startup off for custom profiles unless the same variable is present at login.

## Install on IZIS

The simplest option is to copy the APK to USB storage and open it on IZIS if the system allows sideloading. For guided installation use [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) with adb on PATH. Use a trusted USB or already authorized network ADB connection. No root or firmware change is required. If ADB is already enabled on the board, use `adb connect BOARD_IP:5555` with its address.

1. Save your games and exit IZIS Open Go. Keep the original launcher installed.
2. Run `.venv/bin/python board.py` on Linux or `.venv\Scripts\python.exe board.py` on Windows. The helper accepts only this release's signed APK. Use `--apk "path to APK"` if necessary.
3. If prompted to choose a device, rerun with `--serial SERIAL` using the value in the displayed list. If offline, reconnect. If unauthorized, approve the computer on IZIS.
4. Check the device name. Type **INSTALL**. Android performs an in-place install and checks signing compatibility. The helper verifies installed version and bytes. On slow systems leave the cable connected and allow up to 15 minutes. If installation times out, let Android finish before running the helper again. If signing differs, keep the old installation and contact the maintainer. Never uninstall to bypass a mismatch.

## First connection

Leave the terminal open. The companion listens while KataGo is idle. Choose **New Game → Local Computer** on IZIS, then **Start game**. Select the computer, compare the certificate fingerprint and enter its pairing key privately. The companion displays these in the interactive terminal. For login startup, use `./run.sh --pair` or `run.bat --pair` in a private terminal. Never share them or include them in screenshots.

IZIS Open Go remembers the computer. The first authenticated request opens KaTrain and starts KataGo. Wait for it to be ready and leave it open during play. Exit IZIS Open Go first. Close the KaTrain window to stop the engine, or press Ctrl+C while the terminal is waiting. Restart with the run script.

**Trouble connecting?** Wake the computer and check the terminal. Use **Retry connection** or **Search for computers**. Manual pairing works if broadcasts are blocked. Check guest Wi-Fi isolation. A changed certificate must be checked directly on the desktop. A stopped service needs the run script. If setup failed, check disk space, network and prerequisites, then rerun the installer. Preserve existing profiles and keys.

**Optional Human SL** is needed only for human rank and historical profiles. Stop the companion. On Linux run `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`. In Windows Command Prompt run `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`. This downloads and verifies the official 99 MB network. Restart the companion. [Model notice](HUMAN-SL-LICENSE.txt)

## Update, backup and removal

Stop play, close KaTrain and exit the companion. Copy the entire **runtime** folder to private storage, including pairing, configuration and games. Keep a copy of any external profile and the previous signed APK. To restore, close the companion, preserve the current folder separately, restore the backup to its original path and reinstall in place. Extract the new desktop ZIP over the program files in the same folder and rerun the install script. Keep the existing vendor and runtime folders. Never merge another computer's keys.

- **Ordinary desktop removal** uses `./uninstall.sh` or `uninstall.bat`. This removes this installation's login entry and installer-created virtual environment. Reinstall in the same place to resume.
- **Clean desktop removal** adds `--clean`. Review the listed directories before typing **DELETE IZIS OPEN COMPANION**. This also deletes managed local-9 games, configuration, pairing and the private CPU build. Unmarked, linked or external profiles, optional networks and the upstream source with bundled model remain for manual review. Keep shared assets and source code.
- **Keep Android data** by exiting IZIS Open Go and leaving it installed. Export important games as SGF and keep the provider credentials separately. Android Keystore secrets cannot be restored from a copied preferences file. For **permanent removal**, only after backup, use Android App info → IZIS Open Go → Uninstall and confirm. This deletes private data and requires new pairing. Reinstall the APK and import SGFs for review. SGFs alone cannot restore resumable games or provider access. Never remove the manufacturer launcher.

[Playing guide](https://github.com/pedante/IZIS-Open/blob/main/smart-go/MANUAL.md)
