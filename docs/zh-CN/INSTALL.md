# 安装 IZIS Open，开始第一盘棋

[English](../../smart-go/desktop/QUICKSTART.md) · [下载 Windows 和 Linux 通用安装包](https://github.com/pedante/IZIS-Open/releases/download/v1.0.0-rc.4/IZIS-Open-Setup-1.0.0-rc.4.zip)

## 一次性迁移

**RC3 及更早版本的签名不同。** 安卓 7.1 无法直接覆盖安装。安装程序会在修改棋盘前停止。如果仍有无法恢复且需要保留的内容，请先保留旧应用。

1. 选择**保存并退出**。仅保存在棋盘上的对局和在线对局如需续下，请先下完。打开**棋谱库 → 棋谱详情 → 导出 SGF**，逐局导出重要棋谱及带注释的研习记录。将文件复制到电脑并打开，核对着手、注释和变化。导入 SGF 可复盘，无法恢复进行中的对局。
2. 记下设置、收藏、自定义标题和研习进度，保留原始导入文件。退出电脑端，私下备份整个 `runtime` 目录和自定义配置。在原目录解压 RC4，保留原数据，选择 **2 · 更新**。
3. **确认备份可用后**，再到安卓设置 → 应用中手动卸载旧版 IZIS Open Go。此操作会清除它的私有数据。请保留原厂启动器及所有原厂应用。再次运行安装程序，选择 **3 → 2** 安装棋盘端。
4. 重新配对原电脑端配置。进入**棋谱库 → 我的棋谱 → 来源**，选择**刷新电脑端棋谱**。在**未完棋局**中查看该电脑保存的对局。通过来源重新导入其他 SGF，手动恢复设置和收藏，重新填写 Read19 和 Kifubara 凭据。棋盘本地研习进度和未保存的草稿不会自动迁移。

以后使用同一正式签名的版本可直接更新。请先备份，保留应用并选择 **2 · 更新**。遇到意外的签名变化请停止安装。

## 第一次安装

1. 把完整安装包解压到自己的文件夹，装好后保留这个目录。**Windows 64 位**双击 **INSTALL-WINDOWS.bat**。**Linux x86-64** 在此目录打开终端，输入 `bash install-linux.sh`。
2. 选 **2 · 简体中文**，再选 **1 · 安装**。确认后等 KataGo 试下一手。希望每次登录电脑后都能直接下棋，就同意自动启动电脑端。
3. 在 UniWin M339 上保存并退出棋局。选择安装棋盘应用。若提示需要安卓安装工具，可以同意从 Google 下载。核对设备后再确认安装。请保留原厂启动器。如果没有找到棋盘，可以查看连接帮助或稍后再装。

安装程序会标出已完成的步骤，下载时显示可获取的大小。Git 按对象计数。找不到棋盘时选 **2**，输入棋盘的内网地址，如 `192.168.0.37` 或 `192.168.0.37:5555`。直接回车可重新检测。连接并验证成功后会记住地址。

![Linux 安装菜单，示例选用英语](../../smart-go/desktop/screens/installer.png)

## 选择语言

打开棋盘上的 **设置 → 语言**，选择 **跟随系统**、**English** 或 **简体中文**。如果当前显示英文，请点 **Settings → Language → 简体中文**。应用会记住你的选择。系统语言不受支持时，界面显示英文。电脑端使用安装时选定的语言，已有的 KaTrain 配置保留原来的语言设置。

<img src="../../smart-go/desktop/screens/zh-Hans-dark-home.png" width="214" alt="深色首页"> <img src="../../smart-go/desktop/screens/zh-Hans-light-settings.png" width="214" alt="设置中的语言选项"> <img src="../../smart-go/desktop/screens/zh-Hans-light-connections.png" width="214" alt="连接电脑和在线服务">

## 连接电脑，下第一盘棋

1. 打开电脑端并保持运行。以后可用 **run.bat** 或 **./run.sh** 启动。让棋盘和电脑连上同一个可信的无线网络。
2. 在棋盘打开 **IZIS Open Go → 连接 → 查找我的电脑**，选择自己的电脑。逐位核对两边的八位数字。完全一致才在电脑上选择“是”，再在棋盘上点 **数字一致 · 连接**。如果数字不同，或请求并非自己发起，请拒绝。无需输入数字。
3. 看到 **已连接** 后清空棋盘，选择 **开始对弈 → 本地电脑 → KataGo → 9×9 → 开始对局**。在棋盘中央的九路区域落子，按提示替电脑摆上应手。

<img src="../../smart-go/desktop/screens/zh-Hans-dark-setup.png" width="214" alt="对局设置"> <img src="../../smart-go/desktop/screens/computers.png" width="214" alt="选择电脑"> <img src="../../smart-go/desktop/screens/code.png" width="214" alt="核对数字"> <img src="../../smart-go/desktop/screens/status.png" width="214" alt="已连接">

![电脑上的确认窗口](../../smart-go/desktop/screens/approval.png)

首页、设置、连接和对局设置来自 480 × 854 的安卓 API 25 模拟器，运行的是 RC3。安装和配对示例沿用此前的英文实测截图。模拟器的虚拟网络不支持广播，因此测试时用地址查找电脑。你的电脑名和数字会不同。

**安装是把应用装到棋盘上，配对是让棋盘能请电脑算棋。** 平时只需打开电脑端和棋盘应用。电脑端会在需要时启动 KataGo，无需再开安装程序。

## 在线 AI 可选

安装结束时可选 Read19、Kifubara、两者都设置或 **4 · 暂时跳过**。首次安装可先跳过，完成配对后再选安装菜单 **3 → 4**。在已配对的棋盘打开 **连接 → 高级设置 → 用手机配置 → 高级详情**，在电脑安装程序输入临时 HTTPS 链接。逐位核对两边的 SHA-256 指纹，不同就取消。确认可以替换原凭据后，在隐藏输入框粘贴凭据。第二项服务需重新打开临时链接。若验证失败，可换新链接重试或跳过。

本地 KataGo 无需账号。[Read19](https://read19.com/developers) 和 [Kifubara](https://kifubara.app/katrain) 需要个人账号，分析可能收费。在 **连接** 中选择 **连接 Read19** 或 **连接 Kifubara**，用手机扫码，或在电脑浏览器打开 **高级详情** 中的临时链接。若浏览器提示证书警告，请先与棋盘 **高级详情** 中的证书指纹核对。无法核对时请关闭网页，通过棋盘上的 **高级设置** 手动填写。

只在服务商官网登录。将 Read19 的 `kg_live_` 分析密钥或完整的 KaTrain WSS 地址，或 Kifubara 的个人 WSS 地址，粘贴到棋盘私密网页的对应栏目。不要填写账号密码。每次保存一个服务，保存后或五分钟后网页关闭。保存成功后可在棋盘上点 **测试连接**，也可以稍后选 **管理连接 → 测试连接**。保存成功只表示凭据已保存。连接失败时，请检查账号和剩余额度，再重试。只填 Read19 地址时无法查询用量。局面直接发送给所选服务商。

请勿分享临时链接或二维码。页面开放时，同一子网中拿到链接的人可能修改设置。在棋盘上忘记电脑不会撤销配对密钥的其他副本。若密钥泄露，请先停止电脑端，更换配对身份后再连接。

## 连不上时

- **安装时找不到棋盘**　打开棋盘的安卓设置，进入 WLAN，点已连接的网络，查看 IP 地址。固件不同，菜单名称可能略有差异。在安装程序里选连接帮助，输入这个地址即可。如有提示，只授权自己的电脑。安装中断时等棋盘恢复响应后再重试。仅已确认的旧测试版按上文迁移。其他签名异常请停止安装。
- **棋盘不允许安装**　M339 以往实测通过的是已授权的网络 ADB 安装。USB 调试和未配置棋盘的自动发现尚未验证。程序检查已连接设备和上次成功的地址，不扫描整个网络。默认安装端口为 5555。如果棋盘尚不允许安装，请向经销商确认支持的安装方法。下棋无需开启调试。
- **下棋时找不到电脑**　唤醒电脑，启动电脑端，点 **重试**。避开访客网络。仅在可信的私人网络中允许电脑端通信（TCP 和 UDP 8767），不要在路由器上转发端口。广播受限时，可在查找窗口的 **高级设置** 中输入电脑的内网地址。
- **电脑身份变化**　先检查选中的电脑，尽量恢复原配置。只有确认变更符合预期时才重新配对，核对两边的数字。断线后先核实局面再补棋。
- **修复或更改设置**　打开原目录的安装程序，选 **3**。接着选 **1** 修复电脑端，选 **2** 补装棋盘应用，选 **3** 开关自动启动，选 **4** 配置在线 AI。请勿公开 `.izis-setup.log`。
- **缺少组件**　Windows 可按提示为当前用户安装，或安装带 Launcher 和 Tk 的 [Python 3.13 x64](https://www.python.org/downloads/windows/) 和带 OpenSSL 的 [Git](https://gitforwindows.org/)。Linux 需要图形桌面、Git、curl、OpenSSL、util-linux 和含 venv、Tk 的 Python 3.13，或 uv。经你同意后，程序可以自动下载并校验 [Google 安卓安装工具](https://developer.android.com/tools/releases/platform-tools/)。
- **卸载**　选 **4** 移除电脑端运行环境和自动启动项，保留下载文件、棋谱、配对和棋盘应用。安卓卸载会清除应用私有数据。请先导出重要棋谱并妥善保存凭据。SGF 不能恢复进行中的对局。

## 进阶安装

Setup 包比单独的电脑端 ZIP 多了同版签名 APK 和校验值。运行前用外部 SHA256SUMS 核对下载文件。分开下载时，把同版 APK 放到安装脚本旁。安装程序核对 KaTrain 版本和标准模型，下载时校验官方 [KataGo 1.18.1 CPU 引擎](https://github.com/lightvector/KataGo/releases/tag/v1.18.1)，再让它在九路盘上实际算一手。不需要独立显卡。

- 手动安装电脑端运行 `bash install.sh` 或 `install.bat`，加 `--autostart` 可设置登录启动。在私密终端用 `./run.sh --pair` 或 `run.bat --pair` 查看配对信息。
- 手动通过 ADB 安装时，把 adb 放到 PATH。装好电脑端后，运行 `.venv/bin/python board.py` 或 `.venv\Scripts\python.exe board.py`。加 `--check` 只检查安装包，`--apk "路径"` 指定文件，`--serial 设备号` 选择设备。手动方式需自己确认目标设备。覆盖安装时 Android 会检查签名兼容性。两种方式都会事先核对已知旧版，或调用已有的 Android SDK apksigner 检查签名。两种方式都会核对新版安装包，装好后回读版本和文件。
- 拟人和历史棋风需要可选 Human SL 模型。先关闭电脑端。Linux 运行 `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'`。Windows 命令提示符运行 `.venv\Scripts\python.exe -c "from izis_katrain.human_model import install; install('runtime/katago')"`。下载约 99 MB，会校验文件。 [模型说明](../../smart-go/desktop/HUMAN-SL-LICENSE.txt)
- 默认配置在 `runtime/local-9`。没有这个目录而旧的 `runtime/session` 有配置时，会继续用旧目录。用 `IZIS_RUNTIME` 指定其他目录时，安装和启动都要使用同一值。
