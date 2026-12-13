# IZIS Open

<img src="branding/izis-open.svg" alt="Black Go stone on a wooden board" width="104" align="right">

**Play · Learn · Analyze**

Play Go with real stones on the **UniWin M339**. **IZIS Open Go** runs on the board's touchscreen and uses its stone sensors and intersection LEDs. **IZIS Open Companion** runs KaTrain and KataGo on your computer. An independent community project, unaffiliated with the board manufacturer.

[Downloads](https://github.com/pedante/IZIS-Open/releases) · [Install and update](smart-go/desktop/QUICKSTART.md) · [Player guide](smart-go/MANUAL.md) · [简体中文](docs/zh-CN/README.md)

| Play | Learn | Analyze |
| --- | --- | --- |
| <img src="docs/presentation/screens/dark-setup.png" width="240" alt="Dark new game screen with local AI settings"> | <img src="smart-go/screens/library/light-grid.png" width="240" alt="Light historical games grid with board thumbnails"> | <img src="smart-go/audit/v0.9.0/screens/08-review-score.png" width="240" alt="Review score shown in the app"> |
| Choose a board size and opponent. Follow the LEDs to place replies and restore the position. | Browse professional and personal SGFs. Replay, guess, annotate, and explore Josekipedia. | Compare candidates, win rate, ownership and variations with KataGo. |

[Explore the full showcase](docs/presentation/SHOWCASE.md) · [Feature inventory](docs/FEATURES.md) · [Launcher and icon gallery](branding/README.md)

## Start playing

1. Download the board APK and desktop ZIP from the **same release**. Extract the desktop ZIP to a private folder. Follow the [installation guide](smart-go/desktop/QUICKSTART.md).
2. On Linux x86-64, run `./install.sh`, then `./run.sh`. On Windows x64, run `install.bat`, then `run.bat`.
3. Install the APK on the M339, keep the stock launcher enabled, and quit any stock match. Clear the board, then choose **New Game → Local Computer**. Pair privately on the same trusted network.

The downloadable build and its status are listed on the Releases page. Some screenshots and earlier builds use the previous Smart Go branding. [Release acceptance and platform scope](docs/RELEASE.md)

## For developers

[Android build and development](smart-go/README.md) · [Hardware and AIDL](hardware/README.md) · [Wire protocol](hardware/protocol-reference.md) · [Browser simulator](hardware/simulator/izis_simulator.html)

Thanks to [yzkj2213](https://github.com/yzkj2213/CodeLibSerialPort), [xieren58](https://github.com/xieren58/ProtocolDemo), [wjchen-vlsi](https://github.com/wjchen-vlsi/izis_go_board_reng), and [SaberZan](https://github.com/SaberZan/yinzhi_qipan_weiqi) for protocol and interoperability references, and the [KaTrain](https://github.com/sanderland/katrain) and [KataGo](https://github.com/lightvector/KataGo) contributors for the desktop and engine foundations.

[MIT license](LICENSE) · [Simulator license](hardware/simulator/LICENSE). Manufacturer APKs, firmware and proprietary SDK components are external to this repository.
