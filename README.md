# IZIS Open

<img src="branding/izis-open.svg" alt="Black Go stone on a wooden board" width="104" align="right">

**Play · Learn · Analyze**

IZIS Open Go and IZIS Open Companion are independent community software, unaffiliated with the board manufacturer. The linked release candidate and earlier screenshots still carry the previous name.

Play Go with real stones on the UniWin M339. IZIS Open Go brings local KataGo opponents, guided game review and Josekipedia study to the board's touchscreen. The original manufacturer launcher stays installed and provides access to the board sensors and lights.

**[Download the 0.9.2 release candidate](https://github.com/pedante/IZIS-Open/releases/tag/v0.9.2-rc.2)** · [Install](smart-go/desktop/QUICKSTART.md) · [Player's guide](smart-go/MANUAL.md) · [Test status](smart-go/V0.9_STATUS.md) · [Android assessment](smart-go/ANDROID-EDITION.md) · [Icons and launchers](branding/)

<img src="smart-go/screens/dark-home.png" width="245" alt="IZIS Open Go home in dark mode"> <img src="smart-go/screens/light-setup.png" width="245" alt="Choosing a local opponent in light mode">

## Start playing

1. Download the APK and desktop ZIP. Unpack the ZIP into a private folder on your computer. Place the APK next to the scripts.
2. Follow the [desktop prerequisites](smart-go/desktop/QUICKSTART.md). Open a terminal in the folder and run the two commands for your system.

| Computer | Install once | Start |
| --- | --- | --- |
| Linux x86-64 | `./install.sh` | `./run.sh` |
| Windows x64 candidate | `install.bat` | `run.bat` |

3. Install the APK on IZIS using the [guided updater or USB](smart-go/desktop/QUICKSTART.md#install-on-izis). Close stock games and clear the board.
4. Choose **New Game → Local Computer**. Select your computer and pair with the details shown in the terminal. Keep the computer awake on the same trusted network.

The companion starts KaTrain and the KataGo CPU engine when requested. A graphics card is optional. Offline game review works without a computer. Read19 and experimental Kifubara connections need a provider account. macOS and other IZIS models are unverified.

## What you can do

- Play 9×9, 13×13 or 19×19. Choose a rank, style, teaching behavior or fixed handicap. Save unfinished games and continue later.
- Bring your own SGFs or browse supported historical sources. Review mistakes, follow candidate sequences, focus analysis on a rectangle and save personal variations.
- Explore Josekipedia with numbered continuations, source explanations, Guided and Guess modes. Adjust the physical LEDs for different lighting.

This unofficial community project is in physical acceptance. Review [known limitations](smart-go/V0.9_STATUS.md) before installing. Back up your records and keep the original signing identity for updates. No manufacturer firmware changes are required.

## For developers

[Architecture, builds and tests](smart-go/README.md) · [Hardware and Android service](hardware/README.md) · [Browser simulator and bridge](hardware/README.md#simulator-and-bridge)

## Credits

- **yzkj2213** published the Chinese IZIS serial SDK, including `SerialConnectDirect`, the service client and the manufacturer's protocol PDF. [CodeLibSerialPort](https://github.com/yzkj2213/CodeLibSerialPort)
- **xieren58** published the Chinese IZIS protocol demo for the older PL2303 USB transport. [ProtocolDemo](https://github.com/xieren58/ProtocolDemo)
- **wjchen-vlsi** published the reverse-engineered protocol notes, browser simulator, command CLI and original Android TCP bridge. [izis_go_board_reng](https://github.com/wjchen-vlsi/izis_go_board_reng) · [IZISBridge](https://github.com/wjchen-vlsi/IZISBridge)
- **SaberZan** published an independent Unity integration that uses the direct serial SDK. [yinzhi_qipan_weiqi](https://github.com/SaberZan/yinzhi_qipan_weiqi)
- **sanderland**, **lightvector** and their contributors maintain the desktop app and analysis engine used by IZIS Open Go. [KaTrain](https://github.com/sanderland/katrain) · [KataGo](https://github.com/lightvector/KataGo)

The project retains its [MIT license](LICENSE) and the [simulator's original MIT notice](hardware/simulator/LICENSE). The Android source includes minimal AIDL declarations for interoperability with the installed launcher. The manufacturer APKs, native libraries, Chinese SDK and proprietary dependencies are external to this repository. Public source access alone does not grant redistribution rights for those components.
