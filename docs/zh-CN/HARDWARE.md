# 隐智电子棋盘硬件与协议

[English](../../hardware/README.md) · [完整协议参考](../../hardware/protocol-reference.md) · [安装](INSTALL.md)

项目在 UniWin M339 上验证，控制器为 RK3399，安卓 API 25，内存 4 GB。独立 MCU 连接霍尔传感器、格点 LED 和计时按键。安卓启动器与 MCU 固件独立更新。

## 两条接口

- **原厂安卓服务**。原厂启动器持有 UART，应用用 AIDL 与其通信。保留启动器并使用单一棋盘客户端。IZIS Open Go 使用这条路径。
- **直连串口**。仅供有合法 UART 权限且能保证独占的开发环境。已审查 SDK 的 `SerialConnectDirect` 为 3 Plus 5G 一代提供 JNI 接口，常见为 `/dev/ttyS1`、115200、8N1、原始模式。具体环境需核对。不要放宽设备节点权限或与原厂应用同时占用。旧 PL2303 USB 的 ProtocolDemo 可作协议参考。

绑定动作是 `com.lxf.aidl.SerialServer`，启动器包为 `com.example.lxf.laucher2`（保留原拼写）。测试的 1.1.4 导出 `cn.izis.desktop.services.SerialConnectService`。出厂 1.1.2 同一动作的接口尾部较旧。Binder 描述符是 `com.example.lxf.laucher2.ISerialService` 与 `com.example.lxf.laucher2.ISerialServiceListener`。

服务事务 1–3 顺序为注册监听、注销监听、发送。回调 1–6 分别是接收、接收错误、发送状态、连接成功、连接失败和连接错误。1.1.4 增加回调 7 `onClose()` 与事务 14 `close(boolean)`。等待连接回调再发查询。Binder 写完成只是 IPC 确认。MCU 的确认帧需单独等待。退出时清灯、注销监听、解绑。远程 close 会停止共享连接，正常解绑使用本地监听清理。

## 帧、坐标与时序

帧用 ASCII 的 `~` 起始、`#` 结束。一次读取可能不足一帧，也可能包含多帧。缓存到完整帧再解析。上次发送结束后至少等 80 ms。清灯或高负载操作初测建议 240 ms；当前程序用 240 ms 硬件发送间隔并等待确认。默认只做查询和少量低亮度提示。把校准、阈值、固件写入和密集高亮测试留在专门环境。

| 命令或报告 | 用途 |
| --- | --- |
| `~GVE#` → `~VERxxx#` | 查询 MCU 版本 |
| `~STA#` → `~SDA<data>#` | 读取完整快照。19 路为 361 位数字，0 空、1 黑、2 白 |
| `~CTS1#` / `~CTS0#` → `~UDS1#` / `~UDS0#` | 开关全局变化快照。应用使用 STA 轮询并保留全局设置 |
| `~BKY#`、`~WKY#`、`~BTK#`、`~WTK#` | 黑白方短按、长按事件。旧 SDK 名称有双击表述 |
| `~SHP181,r000g008b000,1#` → `~HCS#` | 以低亮度标记中心。新的 SHP 替换上一个，可用 RGB 全零关闭针对点 |
| `~HOTA…N1#` 至 `~HOTA…N4#` → `~HSM#` | 批量叠加提示。必须提供 A–D 槽位，N 为实际点数，各坐标和颜色分量为三位 |
| `~RGC#` → `~ALC#` | 清空矩阵（含边框），释放前等确认 |

物理位置编号 001–361，中点 181。屏幕从对角以零开始按行编号时，`wire = 361 - (row * 19 + column)`。确认四角、中心和黑白编码后再提交着法。9/13 路使用完整 19 路快照的居中区域，偏移分别为 5 和 3。模拟器的 BOD 逻辑模式可能更改坐标与快照规则。HOTA 是累加显示。硬件最大安全同时点亮数未实测，保持现有亮度和数量限制。

## 数据流与试验

实体落子由传感器生成快照，经 MCU、原厂服务传到棋盘应用。应用将观察及候选着法通过配对 TLS 传给电脑端。引擎返回合法着法和分析结果。原始串口命令留在棋盘上。使用者按文字和 LED 摆放 AI 棋子，传感器确认后进入下一手。

要验证帧解析，可以在仓库使用 Python 3 虚拟环境安装 `websockets==17.4`，运行 `hardware/simulator/izis_simulator_bridge.py`。用浏览器打开 [模拟器](../../hardware/simulator/izis_simulator.html) 连接，再运行 `hardware/simulator/izis_cmd_test.py`。用 00 查询 STA，M 发送低亮度 SHP、HOTA 或 RGC，输入对应确认前缀。Q 退出命令行，Ctrl+C 停止桥接。TCP 5000 监听所有接口，WebSocket 8080 监听本机。仅在受控网络使用。模拟测试与真实棋盘验收应分别记录。

原厂围棋与棋盘专用野狐客户端的接口细节、厂商 PDF、AIDL 文件和串口查询示例见 [英文硬件说明](../../hardware/README.md)。发布材料使用经授权的照片；厂商 APK、私有库和固件不随项目分发。
