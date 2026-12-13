# How IZIS Open Go works with the board

[简体中文](../docs/zh-CN/HARDWARE.md) · [Wire protocol and exact limits](protocol-reference.md) · [Player guide](../smart-go/MANUAL.md)

On the tested UniWin M339, Hall sensors detect stones at the intersections. A separate microcontroller (MCU) reads the sensors and clock buttons and drives the LEDs. The RK3399 computer runs Android 7.1 and draws the touchscreen interface. The Android computer and the MCU communicate over a serial link. They run separate firmware.

```mermaid
flowchart LR
    Sensors["Hall sensors and black/white buttons"] --> MCU["Board microcontroller"]
    MCU --> LEDs["Intersection LEDs and side indicators"]
    MCU <-->|"UART"| Stock["Original launcher serial service"]
    Stock <-->|"Binder / AIDL"| App["IZIS Open Go on Android"]
    App <-->|"Paired TLS · game data"| PC["IZIS Open Companion and KataGo"]
```

## Why we use the manufacturer's service

The stock launcher already knows how to open the board's serial port. Android's Binder lets a separate app call methods on that service. AIDL describes those methods and the callbacks that deliver sensor frames, button events and connection status. IZIS Open Go registers its own listener. No root permission or change to the stock launcher is part of this setup. The downside is that the launcher must remain installed and enabled, and its service and callbacks are shared. [Android AIDL](https://developer.android.com/develop/background-work/services/aidl) · [Our AIDL declarations](../smart-go/app/src/main/aidl/com/example/lxf/laucher2/)

We also investigated direct UART, older PL2303 USB integrations and serial-to-TCP forwarding. The audited manufacturer SDK provides a direct adapter for the 3 Plus 5G generation, typically opening `/dev/ttyS1` at 115200 baud, 8N1 through JNI. Direct access avoids depending on the Binder interface, but the client must have device-node access and arrange exclusive use itself. An authorized ADB shell does not establish access for an ordinary Android app. The audited SDK can attempt to use `su` and change device permissions after a failure. The installed-service approach avoids that path and keeps the original applications usable. The old TCP bridge and browser simulator remain separate test tools. [Manufacturer direct adapter](https://github.com/yzkj2213/CodeLibSerialPort/blob/e53f21a20d90e2bdc925d3b3c72300971230191e/serialport/src/main/java/com/izis/serialport/connect/SerialConnectDirect.java)

| What we inspected | Finding |
| --- | --- |
| Board-specific Fox Go 1.7 | Its Java entry point constructs the direct adapter. The packaged SDK has single-point and full-matrix helpers, including a perimeter overlay. Inspection of those helpers and Unity literals cannot tell us which commands every screen sends. The general Fox client is a different package. |
| Original Go | The inspected 1.5.6 factory build has service integration in its connection activities. The 1.6.4 inspection found board-size switches, batch hints and whole-board rendering, including a lower-brightness matrix choice in a crowded position. It also found alternate legacy transports and teardown calls that change shared state. These are findings about inspected paths and versions. |
| IZIS Open Go | Keeps the serial connection with the launcher. Android sends a small set of validated commands and releases its own listener when done. The normal companion exchanges structured game observations, moves and analysis over TLS. |

## Why the game keeps all 361 positions

The wire snapshot has a color for every point on the 19×19 grid. Even a 9×9 match needs to know when a stone has been left outside the playing area. We center 9×9 and 13×13 on the full grid, with offsets of five and three intersections, and draw a green frame just outside. The recorded small-board comparison explicitly favored keeping the full snapshot because the native size command can change the sensor length and numbering. The current app normally leaves the MCU in full-grid mode. Physical study has one recovery case: a recognized compact snapshot can trigger a request to return to 19×19. It waits for a valid full snapshot before treating the grid as restored.

The app asks for a full snapshot about once a second. It leaves the global change-notification switch alone. The code does not record a separate decision memo for polling. Its practical effect is that the app can recover from a missed event on the next full read and does not have to change another client's settings. A move also needs time to settle. On Android the last changed reading must be at least 600 ms old, and the snapshot must be fresh. Local Computer games additionally wait for the desktop to see the same stable placement. These intervals help explain why a touch or lifted stone may take a moment to register. They are separate from AI search time.

### What the board sees and what the game has accepted

A snapshot is a measurement. The game record is the position that the rules and current controller have accepted. We compare the two before proposing a move. With Local Computer, the companion owns the match. With a cloud opponent, Android applies the rules to its own game. In physical review the selected SGF position is the target.

| When you… | What the app waits for |
| --- | --- |
| Place a stone | One new stone of the expected color on a legal point inside the active grid, with no unrelated stones moved. A misplaced or extra stone gets a correction instead of a move in the record. |
| Capture stones | The controller predicts the legal prisoners. Those stones may be lifted during the placement. Unrelated missing stones must be put back. After the accepted move, clear any prisoners that remain. |
| Follow an AI reply | Put down the indicated stone so the physical board catches up. A tightly checked fast-reply path can recognize the next move once the AI stone has been seen. The app still checks legality and stability. |
| Undo or resume | The target becomes the earlier or saved position. Remove the extras and restore the missing stones. A restored stone is part of synchronization. |
| Start a fixed-handicap game | Begin with a clear board. Match the fixed setup from the companion before White's first turn. |
| Try a teaching move | Interactive teaching can hold a proposed move while it checks the loss. Follow the prompts to keep the move or remove it and try another. A lifted prisoner in the attempted move is treated separately from an unrelated removal. |

## Why we keep the lights sparse

The earlier comparison examined native small-board mode, whole-matrix writes and single-point/batch commands. Native mode changes shared board state. Matrix writes are convenient for complete pictures, but the published protocol and reverse-engineered tests disagree about some zero and brightness behavior. The original software's choice to dim dense patterns was a host-side policy. It did not establish the board's current limit.

The current app builds a low-intensity pattern on Android. **HOTA** sends up to four explicit RGB points for the frame and overlays. **SHP** gives one placement or correction at a time and is used to turn off stale red suggestions. **RGC** clears the matrix, including the frame. **LED** commands control the separate side indicators. Nearby hints and the frame can stay in place during an ordinary change. A review transition that drops or changes earlier points requests a clear first, then rebuilds the still-needed lights. Finish, exit and recovery from an uncertain display can also request a clear. A full-size capture on screen and the few LEDs on the physical board serve different purposes.

The display controller compares the desired points with those acknowledged by the MCU. It keeps one pending LED command, lets new requests replace the desired pattern, and applies the acknowledged changes before calculating the next batch. It can remove some old points with an off update, and models targeted SHP off separately for red suggestions. The manufacturer warns that zero RGB does not always clear a HOTA lamp. Treat the current off handling as implementation behavior with firmware-dependent physical results. A matching acknowledgement says the controller responded. Check the actual lights to establish what went dark.

## Protecting the board

| Safeguard | What it is for |
| --- | --- |
| Local command allowlist and validated coordinates, colors and batch layout | Restricts the effects of bad inputs. The app accepts points 1–361, bounded RGB and batches of one to four. It does not expose firmware, calibration, Hall threshold, dense matrix or unrestricted brightness commands. |
| Small changes and few suggestions | Reduces unnecessary traffic and limits the additional lighting we request. Normal match Best shows up to four red points. Other physical analysis overlays and review pages have smaller caps than the display can show on screen. The frame and a correction are separate from the suggestion cap. |
| Serialized writes, pacing and expected replies | Prevents overlapping output and stops the renderer from assuming a command worked just because Android delivered it to the service. Missing replies leave the display uncertain. Cleanup has bounded clear attempts and reports when it could not confirm the lights are off. |
| Full, valid snapshots and separately checked moves | Prevents stale, incomplete or unexpected observations from quietly becoming accepted moves. The desktop validates requests, the active controller and the move state. |
| Paired game API and local serial writes | The standard companion has no arbitrary serial-command entry point into the Android app. Android generates and checks every hardware write itself. The legacy direct desktop bridge is a separate path. |

[Exact limits, timeout behavior and source links](protocol-reference.md#current-app-limits)

The safeguards reduce avoidable load and unintended operations. They do not replace the board's electrical protections. We have no measured electrical or thermal limit. Source inspection establishes the limits we send, and tests with mock sensors exercise the software. Physical logs record MCU responses such as `HSM`, `HCS` and `ALC`. Direct observations confirm particular lights in particular tests, including earlier Daylight contrast. Full optical and recovery checks are still listed in the [release record](../docs/RELEASE.md).

## Hand the board back to the original app

Use one board app at a time. Two clients can act on the same lamps and share responses that carry no client or transaction ID. A launcher prompt to stop a competing app is not a hardware lock.

Save the match, go to Home, press Back and choose **Exit**. The app cancels queued writes, requests matrix clear, turns off the side indicator if needed, unregisters its own listener and unbinds. It avoids the shared service's close call, which can stop the UART for the next app. If communication fails, guidance and move acceptance wait for fresh data. A lost session or missed clear can leave stale lights. The app can attempt a clear when it gets a fresh session after an uncertain disconnect, but a crash or power loss cannot guarantee cleanup. If lights stay on or cleanup is unconfirmed, stop the handoff and check the board connection first. Once released, open the stock Go app and confirm it detects placement and removal.

[Developer and simulator setup](../smart-go/README.md) · [Hardware research notes](../docs/HISTORY.md#hardware-research)
