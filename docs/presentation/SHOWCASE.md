# IZIS Open Go

**Play · Learn · Analyze**

A community application for the IZIS electronic Go board. Place real stones on the UniWin M339. The touchscreen and intersection LEDs help you play, study and analyze without entering every move twice.

[Project](../../README.md) · [Install](../../smart-go/desktop/QUICKSTART.md) · [Simplified Chinese](../zh-CN/README.md)

## Play a move. See the reply on the board.

In a local match, the board reports your stone placement. The app verifies the move, the companion asks KataGo for a reply, and the board guides you to the reply's intersection. Physically place that stone to continue. Plain-language instructions help when a stone is out of place or a capture needs removing.

<img src="screens/dark-setup.png" width="240" alt="Local Computer and engine choices in dark mode"> <img src="screens/light-setup.png" width="240" alt="Local Computer and engine choices in light mode">

The diagram describes the verified M339 setup.

```mermaid
flowchart LR
    H["Player places a stone"] --> M["M339 sensors and MCU"]
    M --> S["Stock Android serial service"]
    S --> A["IZIS Open Go"]
    A <-->|"Paired TLS on local network"| C["IZIS Open Companion"]
    C <-->|"Move and position analysis"| K["KataGo"]
    A --> G["Screen coordinates and LED commands"]
    G --> R["Player places the indicated reply"]
    R --> M
```

## Bring a game back to the table

Use compact rows to scan a long list, thumbnails to recognize positions, or the grid to compare boards. Tap a game to see its source and open Review. Browse freely, follow a guided line, or guess the next move. Keep your own notes and save selected branches.

| Compact list | Thumbnails | Grid |
| --- | --- | --- |
| <img src="../../smart-go/screens/library/light-compact.png" width="207" alt="Light compact historical games"> | <img src="../../smart-go/screens/library/dark-list.png" width="207" alt="Dark historical game thumbnail list"> | <img src="../../smart-go/screens/library/light-grid.png" width="207" alt="Light historical game grid"> |

The archive test indexed **97,874 distinct games** on an API 25 emulator. A separate physical M339 Library scroll sample measured **13 ms median** and **18 ms p95** frame time. [Method, themes and results](../../smart-go/screens/library/README.md)

## Study a corner, then test a variation

Josekipedia supplies continuations and source commentary. Guided shows options and a featured move. Guess lets you commit to an answer before revealing it. Local KataGo can analyze a position, a line or a selected region. Step through a candidate sequence and, when synchronized, follow it with physical stones. An analysis result is an estimate; a saved result is the record of the game.

<img src="../../smart-go/audit/v0.9.0/screens/03-josekipedia-guided.png" width="240" alt="Guided Josekipedia source position"> <img src="../../smart-go/audit/v0.9.0/screens/08-review-score.png" width="240" alt="Recorded review score screen">

The Library and study images are earlier real application captures. They illustrate the retained workflows. The branding gallery includes an actual stock launcher capture. A screenshot records screen contents only. [Launcher and icon gallery](../../branding/README.md)

## Switch themes

These are direct Android view captures from the signed candidate on the API 25 test emulator.

| Home | Settings |
| --- | --- |
| <img src="screens/dark-home.png" width="240" alt="IZIS Open Go home in dark theme"> | <img src="screens/dark-settings.png" width="240" alt="Settings in dark theme"> |
| <img src="screens/light-home.png" width="240" alt="IZIS Open Go home in light theme"> | <img src="screens/light-settings.png" width="240" alt="Settings in light theme"> |

## Return to the original board software

Use Save and leave for an unfinished match. Exit from Home and wait for the lights to clear before opening another board app. The stock launcher owns the serial service. Installation uses the signed APK and normal Android upgrade mechanism. [Hardware details](../../hardware/README.md) · [Release evidence](../RELEASE.md) · [Camera shot list and video storyboard](MEDIA.md)
