# IZIS Open

<img src="branding/izis-open.svg" alt="Black Go stone on a wooden board" width="104" align="right">

**Play · Learn · Analyze**

An IZIS electronic Go board looks like a board you would play on with a friend. Its intersections can also sense black and white stones and light up a point. On the UniWin M339, a small touchscreen sits alongside the grid. We wanted to use those parts together so we could play and study with real stones while a Go engine kept track of the position.

**IZIS Open Go** runs on the board. Put down a stone and the app reads the position. In a local AI game, **IZIS Open Companion** on your computer asks KataGo for a reply. The board lights the point and the screen gives you its coordinate. Put down the reply yourself, then play on. You can also load a game from your library, follow a professional's moves, guess the next play in a joseki, or try an AI variation.

We built this as an independent open-source project for people who enjoy Go and electronic boards. The original IZIS launcher still talks to the sensors and LEDs. Our app uses that service while it is open and releases its connection when you exit, so the original apps can stay installed. Board commands stay on Android. The app checks commands and coordinates, limits brightness and batch size, and waits for the board controller to reply. It normally updates only the lights that change. The computer cannot send raw serial commands through the companion. Those limits reduce unnecessary traffic and lighting load. The board's electrical and thermal limits have not been measured. [How the hardware works](hardware/README.md)

<img src="docs/presentation/screens/dark-setup.png" width="235" alt="Choose a local opponent on the IZIS touchscreen in dark mode"> <img src="smart-go/screens/library/light-grid.png" width="235" alt="Historical games with board thumbnails in light mode">

## Get started

The **UniWin M339** is the tested board. For local AI, use a Windows x64 or Linux x86-64 computer on the same trusted network. You can review local SGFs without the computer.

1. Get the APK and companion from the **same published release**. The public 0.9.2 release candidate uses the former Smart Go name. The 1.0 candidate and its guided Setup ZIP are still under review. [Downloads](https://github.com/pedante/IZIS-Open/releases) · [Release status](docs/RELEASE.md)
2. [Install, pair and play your first game](smart-go/desktop/QUICKSTART.md). Start with a clear board and a 9×9 match.
3. [Find something to try in the player guide](smart-go/MANUAL.md), or [see how a session feels](docs/presentation/SHOWCASE.md).

[Documentation index](docs/README.md) · [简体中文](docs/zh-CN/README.md) · [Developer guide](smart-go/README.md) · [Protocol reference](hardware/protocol-reference.md)

Thanks to [the manufacturer SDK contributors](https://github.com/yzkj2213/CodeLibSerialPort), [xieren58](https://github.com/xieren58/ProtocolDemo), [wjchen-vlsi](https://github.com/wjchen-vlsi/izis_go_board_reng), and [SaberZan](https://github.com/SaberZan/yinzhi_qipan_weiqi) for the interoperability work, and to the [KaTrain](https://github.com/sanderland/katrain) and [KataGo](https://github.com/lightvector/KataGo) contributors for the desktop and engine foundations. [Project license](LICENSE) · [Simulator license](hardware/simulator/LICENSE)
