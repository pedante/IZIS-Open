# IZIS Open

<img src="branding/izis-open.svg" alt="Black Go stone on a wooden board" width="104" align="right">

**Play · Learn · Analyze**

An IZIS electronic Go board looks like a board you would play on with a friend. Its intersections can also sense black and white stones and light up a point. On the UniWin M339, a small touchscreen sits alongside the grid. We wanted to use those parts together so we could play and study with real stones while a Go engine kept track of the position.

**IZIS Open Go** runs on the board. Put down a stone and the app reads the position. In a local AI game, **IZIS Open Companion** on your computer asks KataGo for a reply. The board lights the point and the screen gives you its coordinate. Put down the reply yourself, then play on. You can also load a game from your library, follow a professional's moves, guess the next play in a joseki, or try an AI variation.

This is an **independent, unofficial community project**. It uses the original IZIS launcher service for sensors and lights and releases the connection on exit. Keep the manufacturer apps installed. The board controls hardware access. Software limits on commands and brightness do not establish electrical or thermal safety. [How the hardware works](hardware/README.md)

<img src="docs/presentation/screens/dark-setup.png" width="235" alt="Choose a local opponent on the IZIS touchscreen in dark mode"> <img src="smart-go/screens/library/light-grid.png" width="235" alt="Historical games with board thumbnails in light mode">

## Get started

The **UniWin M339** is the tested board. For local AI, use a Windows x64 or Linux x86-64 computer on the same trusted network. You can review local SGFs without a computer. Read19 and Kifubara are optional online services. The board app and installer support English and Simplified Chinese.

**Coming from RC3 or earlier?** [Read the one-time migration steps](smart-go/desktop/QUICKSTART.md#one-time-migration) before removing anything. RC4 uses the permanent signing key.

1. Download the [1.0 RC4 Setup ZIP](https://github.com/pedante/IZIS-Open/releases/tag/v1.0.0-rc.4) for Windows or Linux. This testing release includes the matching board app. [Release status](docs/RELEASE.md)
2. [Install, pair and play your first game](smart-go/desktop/QUICKSTART.md). Start with a clear board and a 9×9 match.
3. [Find something to try in the player guide](smart-go/MANUAL.md), or [see how a session feels](docs/presentation/SHOWCASE.md).

[Documentation index](docs/README.md) · [简体中文](docs/zh-CN/README.md) · [Developer guide](smart-go/README.md) · [Protocol reference](hardware/protocol-reference.md)

## Contribute

See the [Android and Companion guide](smart-go/README.md), [simulator](smart-go/README.md#run-the-wire-simulator) and [tests](docs/TESTING.md). Report reproducible problems in [Issues](https://github.com/pedante/IZIS-Open/issues) with the version, platform and whether you used a physical board. Keep credentials, network details and private games out of reports. Focus pull requests on one change and include the checks you ran.

[Release history](docs/HISTORY.md) · [1.1 roadmap](docs/ROADMAP.md) · [Licenses and attribution](docs/NOTICES.md)

Thanks to [the manufacturer SDK contributors](https://github.com/yzkj2213/CodeLibSerialPort), [xieren58](https://github.com/xieren58/ProtocolDemo), [wjchen-vlsi](https://github.com/wjchen-vlsi/izis_go_board_reng), and [SaberZan](https://github.com/SaberZan/yinzhi_qipan_weiqi) for the interoperability work, and to the [KaTrain](https://github.com/sanderland/katrain) and [KataGo](https://github.com/lightvector/KataGo) contributors for the desktop and engine foundations. [Project license](LICENSE) · [Simulator license](hardware/simulator/LICENSE)
