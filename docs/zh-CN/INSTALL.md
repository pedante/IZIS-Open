# 安装、配对和第一盘棋

[English](../../smart-go/desktop/QUICKSTART.md) · [使用手册](PLAYER.md)

KataGo 负责算棋。KaTrain 在电脑上运行 KataGo，能看分析，也能设置对手的棋力和风格。IZIS Open Companion 把它接到棋盘上。电脑负责搜索，棋盘负责感应、灯光和触屏。选择 **Local Computer** 对弈或 **Local KataGo** 分析时要启动电脑端。查看本地棋谱和已存分析、复习定式缓存不需要电脑。Read19 和实验性的 Kifubara 由棋盘直接连接，需要联网并单独配置服务。

## 下载与安装电脑端

从 [GitHub Releases](https://github.com/pedante/IZIS-Open/releases) 下载同一次发布的 APK、电脑端 ZIP 和校验文件。已公开的 0.9.2 候选版沿用 Smart Go 文件名。源代码里的安装器为其对应的 1.0 候选包锁定校验值。请使用自己下载的 ZIP 里的安装器。把压缩包解到个人目录，APK 放在脚本旁边。

### Windows x64

安装带 **Python Launcher** 的 [Python 3.13](https://www.python.org/downloads/windows/) 和带 OpenSSL 的 [Git for Windows](https://gitforwindows.org/)，确认有 curl。在私有 NTFS 目录打开命令提示符：

```bat
install.bat
run.bat
```

防火墙询问时只在与棋盘相连的私人网络允许 Python。Windows 装卸和启动已在托管 x64 虚拟机验证，Windows 实机到 M339 的局域网联动还需另测。

### Linux x86-64

使用图形桌面。安装 Git、OpenSSL、curl、flock（通常在 util-linux 中）、Python 3，以及带 venv 的 Python 3.13 或 uv。以自己的普通账号在解压目录运行：

```sh
chmod +x install.sh run.sh uninstall.sh
./install.sh
./run.sh
```

两个系统的安装器都会获取固定版本的 KaTrain、标准 B10 模型和 KataGo 1.18.1 CPU 引擎，做校验并实际请求一手棋。看到 **PASS** 再启动。首次准备要联网，之后本地对弈走局域网。CPU 引擎不需要独立显卡，KaTrain 窗口需要图形桌面。

## 安装棋盘应用

设备允许时，可把同版签名 APK 放到 U 盘，在棋盘上打开。也可以用发布包里的 `board.py`。安装 [Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools) 后把 adb 放到 PATH。使用可信的 USB 连接或已授权的局域网 ADB。保留原厂启动器，无需 root 或刷固件。

1. 先保存并退出棋盘上的旧应用。Linux 运行 `.venv/bin/python board.py`，Windows 运行 `.venv\Scripts\python.exe board.py`。
2. APK 不在默认位置就加 `--apk "文件路径"`；只校验文件可加 `--check`。多个设备同时连接时，用 `--serial SERIAL` 指定棋盘。
3. 核对设备，输入 **INSTALL**。安装器原地安装，再核对设备中的版本和文件。慢速首次安装可等待 15 分钟。超时后等系统完成再试。签名不符时保留旧应用与数据，找同签名的 APK。卸载会清除数据及原有密钥库访问。

## 第一次配对并开局

1. 保持电脑端运行和电脑唤醒，两个设备连到同一可信网络。在棋盘进入 **New Game → Set up Local Computer**，或 **Connections → Configure connections** 选择本地电脑。
2. **Find local computer** 在局域网广播发现电脑，默认 UDP 8767。搜到的是地址，要亲自在电脑上核对证书指纹。配对窗口需要地址、端口、指纹和配对密钥。私有终端可看到这些信息，打开 KaTrain 后也可以用 **Android pairing**。
3. 保存后可用 **Connections → Test connection**。退出原厂棋局、清空实体棋盘，选 **New Game → 9×9 → Local Computer**，选择 **KataGo** 或 **KaTrain**，然后 **Start game**。同步后按提示落子。 [第一盘棋怎么下](PLAYER.md#和-ai-下一盘)

运行脚本先启动监听器。有已配对的有效请求后，才按需打开 KaTrain 并预热 KataGo。广播发现本身不会启动引擎。监听器若已退出，先在电脑上重新运行脚本。棋盘通常先试原地址，重试时能寻找换地址的同一证书和密钥。换了身份则需要重新核对并配对。

## 日常使用与可选设置

对弈前先运行电脑端，期间保持电脑唤醒。结束时先退出棋盘应用，再关闭 KaTrain 窗口或在等待的终端按 Ctrl+C。

- 要登录后启动，运行安装脚本并附加 `--autostart`。可以在系统的启动应用设置中关闭。可在私有终端运行 `./run.sh --pair` 或 `run.bat --pair` 查看配对内容。
- 拟人和历史棋风需要可选 Human SL 模型。先关闭电脑端。Linux 运行 `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`。Windows 命令提示符运行 `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`。下载约 99 MB，会校验文件。 [模型说明](../../smart-go/desktop/HUMAN-SL-LICENSE.txt)
- 默认配置在 `runtime/local-9`。没有这个目录而旧的 `runtime/session` 有配置时，会继续用旧目录。用 `IZIS_RUNTIME` 指定其他目录时，安装和启动都要使用同一值。

## 更新、备份与卸载

先退出棋盘应用和电脑端，私下备份整个 `runtime` 及所有外部配置目录，保留棋局、配置、配对和上一份签名 APK。将新 ZIP 解压到同一路径覆盖发布文件，保留已有的 `runtime` 和 `vendor`，然后再运行安装脚本。恢复备份时先另存当前目录，再在原路径恢复。棋盘 APK 使用新版本的同签名包覆盖升级。

普通卸载使用 `./uninstall.sh` 或 `uninstall.bat`，移除本次安装的登录项与虚拟环境，保留棋局及配对。加 `--clean` 才会删除受安装器管理的本地配置、配对、棋局与引擎，执行前请确认列表和备份。棋盘端的系统卸载会清除应用私有数据。先导出重要棋谱并单独安全备份凭据。SGF 不能还原续局会话，复制加密偏好也无法恢复 Android Keystore 密钥。

## 连不上时

- 先确认电脑已唤醒、电脑端在监听，两台设备在同一网络。访客 Wi-Fi 可能会隔离设备。
- **Retry connection** 重试。广播不通可选 **Manual pairing** 填地址。TCP 8767 用于配对连接，UDP 8767 用于发现。Windows 防火墙仅在私人网放行，请勿在路由器上把端口转发到公网。
- 证书变化时，直接在电脑上核对再重新配对。失败的着法请求可能已到达电脑端，先检查续局后的局面再摆棋。
- **Configure via phone** 提供临时 HTTPS 页面。先核对棋盘显示的指纹，再输入连接信息。无法核对时直接在棋盘输入。页面保存一个服务后关闭，未操作也会过期。反馈问题时请遮住指纹、局域网地址、临时链接和密钥。
