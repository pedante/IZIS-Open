# 安装、配对和第一盘棋

[English](../../smart-go/desktop/QUICKSTART.md) · [使用手册](PLAYER.md)

**以下步骤供拿到 Setup 测试包的棋友试用。** 新安装程序尚未发布。[公开下载](https://github.com/pedante/IZIS-Open/releases) 的旧版仍叫 Smart Go，请按随包说明操作，不要混用不同版本的文件。

## 第一次安装

1. 把 **Setup 压缩包完整解压** 到自己的文件夹，装好后也要保留。电脑保持联网。先保存并退出棋盘上的对局，保留原厂启动器。
2. **Windows 64 位** 双击 **INSTALL-WINDOWS.bat**。**Linux x86-64** 在解压目录打开终端，输入 `bash install-linux.sh`。使用普通账号即可。
3. 选 **1** 完整安装。提示缺少组件时，请看[安装帮助](#安装遇到问题怎么办)。看到 **电脑端安装成功** 后，如果希望每次登录时自动启动，输入 **y**。
4. 如果 M339 支持 USB 调试，用数据线连接，解锁棋盘，只授权自己的电脑，按回车检测。已有局域网调试授权的，也可以直接输入棋盘的 IP 和端口。核对型号和设备编号，确定是自己的棋盘，再输入 **INSTALL**。等到提示 **棋盘端安装并校验成功**。
5. 输入 **y** 启动电脑端。配对时保留这个窗口，不要把窗口内容发给别人。

**棋盘不在手边？** 提示连接时输入 **S**。即使棋盘暂时装不上，电脑端也能保留。以后重新打开安装程序选 **3** 就能单装棋盘端。只装电脑端选 **2**，用新版安装包更新选 **4**，退出选 **5**。

## 第一次配对并开局

1. 保持电脑端运行和电脑唤醒，两个设备连到同一可信网络。在棋盘进入 **New Game → Set up Local Computer**，或 **Connections → Configure connections** 选择本地电脑。
2. **Find local computer** 在局域网广播发现电脑，默认 UDP 8767。搜到的是地址，要亲自在电脑上核对证书指纹。核对后再输入配对密钥。手动配对时要填写地址、端口、指纹和配对密钥。私有终端可看到这些信息，打开 KaTrain 后也可以用 **Android pairing**。
3. 保存后可用 **Connections → Test connection**。退出原厂棋局、清空实体棋盘，选 **New Game → 9×9 → Local Computer**，选择 **KataGo** 或 **KaTrain**，然后 **Start game**。同步后按提示落子。 [第一盘棋怎么下](PLAYER.md#和-ai-下一盘)

运行脚本先启动监听器。有已配对的有效请求后，才按需打开 KaTrain 并预热 KataGo。广播发现本身不会启动引擎。监听器若已退出，先在电脑上重新运行脚本。棋盘通常先试原地址，重试时能寻找换地址的同一证书和密钥。换了身份则需要重新核对并配对。

## 什么时候需要电脑？

KataGo 负责算棋。KaTrain 在电脑上运行 KataGo，能看分析，也能设置对手的棋力和风格。IZIS Open Companion 把它接到棋盘上。电脑负责搜索，棋盘负责感应、灯光和触屏。选择 **Local Computer** 对弈或 **Local KataGo** 分析时要启动电脑端。查看本地棋谱和已存分析、复习定式缓存不需要电脑。Read19 和实验性的 Kifubara 由棋盘直接连接，需要联网并单独配置服务。

平时如果电脑端还没启动，Windows 双击 **run.bat**，Linux 运行 `./run.sh`。下完后先在棋盘上保存退出，再关 KaTrain 窗口，或在等待连接的终端按 Ctrl+C。想改成手动启动，可在系统的启动应用设置中关闭登录启动。

## 更新、备份与卸载

先退出棋盘应用和电脑端，私下备份整个 `runtime` 及所有外部配置目录，保留棋局、配置、配对和上一份签名 APK。将新 ZIP 解压到同一路径覆盖发布文件，保留已有的 `runtime` 和 `vendor`，重新打开安装程序选 **4**。这一步使用刚解压的文件，不会另找新版。只更新棋盘端可选 **3**。恢复备份时先另存当前目录，再在原路径恢复。棋盘 APK 使用新版本的同签名包覆盖升级。

普通卸载使用 `./uninstall.sh` 或 `uninstall.bat`，移除本次安装的登录项与虚拟环境，保留棋局及配对。加 `--clean` 才会删除受安装器管理的本地配置、配对、棋局与引擎，执行前请确认列表和备份。棋盘端的系统卸载会清除应用私有数据。先导出重要棋谱并单独安全备份凭据。SGF 不能还原续局会话，复制加密偏好也无法恢复 Android Keystore 密钥。

## 安装遇到问题怎么办？

- **Windows** 请用自己的 NTFS 文件夹。按提示安装带 Python Launcher 的 [Python 3.13 64 位版](https://www.python.org/downloads/windows/) 和带 OpenSSL 的 [Git for Windows](https://gitforwindows.org/)，确认有 curl，再打开安装程序。
- **Linux** 使用图形桌面。可用软件管理器安装 Git、OpenSSL、curl、util-linux（含 flock）以及带 venv 的 Python 3.13，也可用 uv 准备 Python 环境。菜单需要 Python 3.9 或更新版本，电脑端使用 3.13。
- **缺少 Platform-Tools**。这是电脑安装棋盘应用所需的工具。按提示打开 [谷歌官方下载页](https://developer.android.com/tools/releases/platform-tools)，阅读条款，下载对应版本，把解压出来的 **platform-tools** 文件夹放到安装程序旁边，再按回车。无需全局安装。
- **找不到棋盘或未授权**。检查数据线和棋盘上的授权提示。有多个设备时按编号选择，不确定就先断开其他设备。局域网方式只适用于已授权的可信内网 IPv4 地址和端口。日常配对不用开启网络调试。棋盘允许时，也可从 U 盘直接打开同版签名 APK。
- **中断或拒绝安装**。棋盘安装最长可等 15 分钟。超时后等 Android 完成操作，再从原目录重试。配对文件不完整时，从备份恢复整套文件。如果签名不符或旧版无法识别，**保留原应用和数据，切勿卸载重装来绕过检查**。

## 连不上时

- 先确认电脑已唤醒、电脑端在监听，两台设备在同一网络。访客 Wi-Fi 可能会隔离设备。
- **Retry connection** 重试。广播不通可选 **Manual pairing** 填地址。TCP 8767 用于配对连接，UDP 8767 用于发现。Windows 防火墙仅在私人网放行，请勿在路由器上把端口转发到公网。
- 证书变化时，直接在电脑上核对再重新配对。失败的着法请求可能已到达电脑端，先检查续局后的局面再摆棋。
- **Configure via phone** 提供临时 HTTPS 页面。先核对棋盘显示的指纹，再输入连接信息。无法核对时直接在棋盘输入。页面保存一个服务后关闭，未操作也会过期。反馈问题时请遮住指纹、局域网地址、临时链接和密钥。

## 进阶安装

Setup 包比单独的电脑端 ZIP 多了同版签名 APK 和校验值。运行前用外部 SHA256SUMS 核对下载文件。分开下载时，把同版 APK 放到安装脚本旁。安装程序核对 KaTrain 版本和标准模型，下载时校验官方 [KataGo 1.18.1 CPU 引擎](https://github.com/lightvector/KataGo/releases/tag/v1.18.1)，再让它在九路盘上实际算一手。不需要独立显卡。

- 手动安装电脑端运行 `bash install.sh` 或 `install.bat`，加 `--autostart` 可设置登录启动。在私密终端用 `./run.sh --pair` 或 `run.bat --pair` 查看配对信息。
- 手动通过 ADB 安装时，把 adb 放到 PATH。装好电脑端后，运行 `.venv/bin/python board.py` 或 `.venv\Scripts\python.exe board.py`。加 `--check` 只检查安装包，`--apk "路径"` 指定文件，`--serial 设备号` 选择设备。手动方式需自己确认目标设备。覆盖安装时 Android 会检查签名兼容性。引导安装还会事先核对已知旧版，或调用已有的 Android SDK apksigner 检查签名。两种方式都会核对新版安装包，装好后回读版本和文件。
- 拟人和历史棋风需要可选 Human SL 模型。先关闭电脑端。Linux 运行 `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`。Windows 命令提示符运行 `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`。下载约 99 MB，会校验文件。 [模型说明](../../smart-go/desktop/HUMAN-SL-LICENSE.txt)
- 默认配置在 `runtime/local-9`。没有这个目录而旧的 `runtime/session` 有配置时，会继续用旧目录。用 `IZIS_RUNTIME` 指定其他目录时，安装和启动都要使用同一值。
