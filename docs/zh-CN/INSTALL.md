# 安装和维护 IZIS Open

[English](../../smart-go/desktop/QUICKSTART.md) · [使用手册](PLAYER.md) · [硬件与协议](HARDWARE.md)

需有 UniWin M339 棋盘、可用的原厂启动器、一台 Linux x86-64 或 Windows x64 电脑，以及双方可互访的可信局域网。安装期间保留原厂启动器和现有应用的数据。

1. 从 [GitHub Releases](https://github.com/pedante/IZIS-Open/releases) 下载同一个发行版本的 APK、电脑端 ZIP 和 SHA256SUMS。当前公开的旧候选版仍使用 Smart Go 文件名。解压到自己可访问的私有目录，APK 放在脚本旁边。
2. 按下表安装依赖，以普通用户运行安装脚本。安装时会从官方仓库取得固定版本的 KaTrain、标准 B10 模型和 KataGo 1.18.1 CPU 引擎，校验下载并实际请求一手棋。看到 PASS 后再启动。
3. 安装棋盘 APK。若棋盘允许，可从 U 盘打开安装包。也可使用下文的 ADB 安装器。
4. 保持电脑端运行。退出原厂棋局、清空实体棋盘并打开 IZIS Open Go，从 **New Game → Local Computer** 进入，选择电脑，对照证书指纹后在私下输入配对密钥。

| 系统 | 准备 | 安装 / 启动 / 普通卸载 |
| --- | --- | --- |
| Linux x86-64 | 图形桌面、Git、OpenSSL、curl、flock、Python 3.13 与 venv，或安装 uv | `./install.sh` / `./run.sh` / `./uninstall.sh` |
| Windows x64 | Python 3.13（含 py 启动器）、Git for Windows（含 OpenSSL）、curl。在私有 NTFS 路径内打开命令提示符 | `install.bat` / `run.bat` / `uninstall.bat` |

Linux 如果解压后脚本无执行权限，运行 `chmod +x install.sh run.sh uninstall.sh`。安装时加 `--autostart` 可注册登录启动。Windows 防火墙仅在私人网络允许 Python。若广播被隔离，可手动填写地址。在路由器上保持 TCP/UDP 8767 对公网关闭。

## 用 ADB 安装或升级棋盘

从 [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) 安装 adb 并添加到 PATH。用 USB 或已授权的局域网 ADB。已启用网络 ADB 时可运行 `adb connect BOARD_IP:5555`。保存棋局并退出棋盘应用，保持原厂启动器启用。

- Linux 运行 `.venv/bin/python board.py`。Windows 运行 `.venv\Scripts\python.exe board.py`。用 `--apk "文件路径"` 选择同批发布的 APK，用 `--check` 仅校验文件。
- 有多个设备时附加 `--serial SERIAL`。确认型号后输入 **INSTALL**。安装器检查发行包并用原地升级方式安装，再核对设备中的版本和文件。慢速首次安装可等待 15 分钟。
- 如遇签名不符，保留现有应用与数据并核对发行来源。如超时，等系统结束安装后重查。棋盘显示未授权时，在设备上允许这台可信电脑。

## 连接、更新与备份

电脑端在等待时不启动引擎，收到已配对的请求后才打开 KaTrain。保持窗口开启，退出顺序为棋盘应用、KaTrain、电脑终端。重连前确认电脑已唤醒，试用 **Retry connection** 或 **Search for computers**。配对指纹变化时直接在电脑上核对。可在私有终端运行 `./run.sh --pair` 或 `run.bat --pair` 查看配对内容。请勿在截图或问题报告中公开指纹、密钥、账号和局域网地址。

更新电脑端前，关闭电脑端和棋盘应用，私下备份整个 `runtime` 及任何外部配置目录。将新 ZIP 解压到同一路径覆盖发布文件，保留已有 `runtime`、`vendor` 和配对身份。再运行安装脚本，再启动。旧配置位于 `runtime/session` 且无 `runtime/local-9` 时会继续使用。自定义目录在安装和启动时都要设置 `IZIS_RUNTIME`。保留上一版签名 APK，重要棋谱另存为 SGF，凭据另作安全备份。

可选 Human SL 模型只供人类风格与历史档案。关闭运行中的电脑端。Linux 运行 `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`。Windows 命令提示符运行 `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`。下载约 99 MB，自动校验。 [模型说明](../../smart-go/desktop/HUMAN-SL-LICENSE.txt)

## 卸载与恢复

普通卸载移除本次安装的登录项与虚拟环境，保留运行目录和棋谱。之后可在原路径重装。只有确实要移除安装器管理的引擎、本地配置、配对和棋谱时才加 `--clean`，先检查列表和备份，再确认。棋盘上保留应用即可保留私有数据；通过系统的应用信息卸载会清除私人数据，重装需要重新配对。安卓系统密钥库中的密钥无法通过复制偏好文件恢复。日常返回原厂应用时只需从主页按返回、选择退出并等灯光清理。
