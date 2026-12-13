# IZIS serial reference

[Hardware explanation](README.md) · [简体中文](../docs/zh-CN/PROTOCOL.md)

## Manufacturer service

On the inspected launcher 1.1.4 (version code 14), bind with `BIND_AUTO_CREATE` to action `com.lxf.aidl.SerialServer` in package `com.example.lxf.laucher2` (original spelling). It exports `cn.izis.desktop.services.SerialConnectService` without a service permission on that build. The factory 1.1.2 launcher (code 12) has the same action and an older interface tail. In the client, the service and callback descriptors are `com.example.lxf.laucher2.ISerialService` and `com.example.lxf.laucher2.ISerialServiceListener`.

- Service transactions 1–3 are register listener, unregister listener and `writeAndFlush(String)`. The SDK exposes additional queue and transport methods. IZIS Open Go uses the first three.
- Callback transactions 1–6 are normal data, receive error, send status, connection success, failure and error. The newer interface adds callback 7 `onClose()` and service transaction 14 `close(boolean)`. Normal release avoids the latter.
- Ready means listener registration completed and the manufacturer reported connection success. Binder return and the shared send notification describe transport activity. Look for an MCU reply separately.

## Frames and coordinates

ASCII frames begin with `~` and end with `#`. If reading a byte stream directly, buffer partial frames and split concatenated frames. The manufacturer service supplies callbacks to this app, which checks the whole snapshot before using it. In 19×19 mode, `SDA` is exactly 361 digits from `0` (empty), `1` (Black), `2` (White).

In the app's full grid, `wire = 361 - (row * 19 + col)` for zero-based row and column. The center is 181. To project a logical 9×9 or 13×13 point, add five or three to each logical coordinate before converting. An 11×11 or 15×15 perimeter outside the playing area uses 40 or 56 frame points respectively. Confirm actual orientation and colors before enabling writes on a different board.

| Frame | Reply | Current use |
| --- | --- | --- |
| `~STA#` | `~SDA<data>#` | Full-grid polling. |
| `~BOD19#` | `~GBS19#` | Physical study recovery after a compact 81-, 169- or 225-digit snapshot. The full valid `SDA` confirms restoration. |
| `~SHP181,r000g008b000,1#` | `~HCS#` | A single point, with zero RGB for targeted off. A new SHP can replace the previous single light. The app removes a previous SHP before replacing it. |
| `~HOTA181r000g008b000B182r008g000b000C001r000g000b000D001r000g000b000N2#` | `~HSM#` | Two points in a four-slot batch. Slots A–D are always present. Use `N1` through `N4` and three digits for each coordinate or channel. |
| `~RGC#` | `~ALC#` | Clear the intersection matrix and frame. Side indicators have separate handling. |
| `~LED11#`, `~LED21#`, `~LED10#` | `~LOS#` | Black, White or off. The app uses `LED10` for off. |
| `~WKY#`, `~WTK#`, `~BKY#`, `~BTK#` | Events from the MCU | White short/long, Black short/long. The app maps them to Policy, Best, Quality and Ownership. Older SDK names mention double clicks. |

## Current app limits

These are source-code limits for IZIS Open Go, in addition to whatever electrical protections exist in the board.

| Limit | Implementation |
| --- | --- |
| Write boundary | The Android Binder client checks every outbound frame again. Allowed literals are exactly `STA`, `BOD19`, `RGC`, `LED10`, `LED11`, `LED21` with framing. The other accepted forms are canonical `SHP` and `HOT` batches. No `GVE`, `CTS`, `RGF`, matrix, calibration, threshold, firmware or global close command on this path. |
| Point and palette | Wire coordinates 001–361, point fields zero-padded. A SHP frame takes the fixed mode `1` and preset-scaled red, green, white or off. A batch is 71 characters with unique active points, 1–4 populated slots, and canonical off padding at 001. It must match the encoder's output exactly. |
| RGB | Settings **Night / Normal / Daylight** use scale values **3 / 6 / 8**. Channels are limited to **0–8**. Each nonzero base channel is rounded by `(base × scale + 4) / 8` with integer division and minimum 1. Batch accepted base tuples `(r,g,b)` are (0,8,0), (8,0,0), (8,8,8), (4,4,0), (0,5,0), (0,3,0), (5,5,5), (3,3,3), (0,0,8), (0,0,5), (0,0,3), plus off after scaling. These are command values, not photometric measurements. |
| Active guides | Best uses up to **4** empty intersections. Match Policy/Quality/Ownership use up to **12** physical marks, with Ownership selecting up to six per color. Review pages use up to **12** options. The small-board frame and one placement/correction indicator are separate. A 12-point overlay cap is not a total-LED limit. |
| Serial timing | One worker schedules write starts at least **240 ms** apart. Board tick is scheduled every **100 ms**, full snapshot request roughly every **1,000 ms** when ready, input debounce **350 ms** per repeated button action. Manufacturer Binder and worker scheduling can add latency. |
| Position timing | Invalid snapshot frames are rejected. Readings older than **30 s** expire. Android compares the full grid and requires at least **600 ms** since the last change. The companion independently checks a full 361-value observation, stream ID and increasing sequence, freshness and **600 ms** stability. Desktop heartbeat sends observations normally every other one-second tick, more often while the position differs when no request is busy. |
| Timeouts and retries | Binding has a **10 s** deadline. One LED command awaits its expected reply for **3 s**. An ordinary batch or SHP miss stops normal lighting and marks state unknown. A missing side-indicator reply is flagged separately. Clear/recovery allows **two total RGC attempts** per clear request. On exit, release is requested after clean state or at the **7 s** cleanup deadline. Binder deregistration runs separately and may still fail. There is no transaction ID in these replies. |
| Companion boundary | The standard Android-driven companion forwards no raw hardware frames. The server bounds requests at **16,384 bytes** and **8** concurrent handlers, checks the pairing token, then validates named operations. Match operations use a **20 s** controller lease where applicable. Move proposals check controller epoch, game/revision, full observation, turn and legality. Recent duplicate proposals are cached by request identity. These checks do not turn the LAN listener into a public endpoint. |

[Binder client](../smart-go/app/src/main/java/cn/izis/izisbridge/BoardServiceClient.java) · [Hardware session](../smart-go/app/src/main/java/cn/izis/izisbridge/BoardHardware.kt) · [LED controller](../smart-go/app/src/main/java/cn/izis/izisbridge/LedController.kt) · [Physical position](../smart-go/app/src/main/java/cn/izis/izisbridge/PhysicalPosition.kt) · [Match service](../smart-go/app/src/main/java/cn/izis/izisbridge/TrainingService.kt) · [Companion controller](../smart-go/desktop/izis_katrain/control.py)

The desktop teaching loss threshold is a game setting. It does not change Hall sensor thresholds.

## Other commands found in research

These are reference notes about manufacturer documentation, older apps or the community simulator. They are outside the current app's serial allowlist except for the explicit `BOD19` recovery above. Shared settings or whole-board commands can interfere with other clients. Use a simulator for experiments.

| Family | What the sources describe |
| --- | --- |
| `GVE → VER`, `CTS0/CTS1 → UDS` | Query MCU version and switch global change reports. |
| `BOD09/13/15/19 → GBS` | Change logical size and possibly native frame, payload count and numbering. The older simulator covers 9/13/19. |
| `TLO → TLS`, `RGF → SIC` | Single-point plus side-indicator behavior, and interior clear preserving a native frame in inspected paths. Neither establishes behavior for the app's software frame. |
| `SAL / SAM / SAW → ALS` | Whole-matrix high/medium/low tiers. Manufacturer documentation assigns zero a preserve meaning. The simulator rewrites points, so an all-zero simulation cannot verify hardware clear. |
| `SAR → ALS` | Expanded palette and zero-off in the PDF. Older observations differ on how bright palette steps look. |
| `RLO / RLT / RLW → DSC`, `AWO` | Built-in drawing patterns and prompt buzzer. Older warning commands were silent in some tests. |
| `GSV / SEP / ADJ` | Historical threshold and calibration leads. Exact effects and persistence are unverified here. Leave those operations to the stock workflow. |

The SDK has a normal 80 ms interval and uses a threefold interval for some heavy commands. Older queued senders commonly waited about 500 ms per attempt and retried. Firmware, SDK and simulator behavior should be recorded separately. [Manufacturer protocol PDF](https://github.com/yzkj2213/CodeLibSerialPort/blob/e53f21a20d90e2bdc925d3b3c72300971230191e/protocol/隐智第三代电子棋盘应用开发通信协议20230615.pdf) · [Community protocol observations](https://github.com/wjchen-vlsi/izis_go_board_reng/blob/main/izis_protocol_spec.md) · [Older USB demo](https://github.com/xieren58/ProtocolDemo)

## Read-only UART example for a controlled lab

With Python and `pyserial` available **on the UART host**, this example opens the port once and queries firmware and sensors. Use it only after confirming permissions and that the launcher and other apps have released the UART. The queries do not change MCU settings.

```python
import re
import time

import serial

with serial.Serial("/dev/ttyS1", 115200, timeout=0.2, write_timeout=1,
                   exclusive=True) as port:
    buffer = bytearray()
    for command, expected in [(b"~GVE#", rb"~VER[^~#]+#"),
                              (b"~STA#", rb"~SDA[012]{361}#")]:
        port.write(command)
        port.flush()
        deadline = time.monotonic() + 2
        while time.monotonic() < deadline:
            buffer.extend(port.read_until(b"#", size=512))
            match = re.search(expected, buffer)
            if match:
                print(match.group().decode("ascii"))
                del buffer[:match.end()]
                break
            if len(buffer) > 1024:
                del buffer[:-512]
        else:
            raise TimeoutError(f"No expected response to {command!r}")
        time.sleep(0.08)
```

The pySerial exclusive flag only coordinates clients that honor the same lock. The direct example has no root fallback. On Android, use a compatible JNI serial library or the installed service when the app has no UART access. ProtocolDemo's older PL2303 USB transport is useful as a protocol reference. [ProtocolDemo](https://github.com/xieren58/ProtocolDemo)
