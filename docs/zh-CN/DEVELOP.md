# 开发和测试 IZIS Open

[English](../../smart-go/README.md) · [用户安装](INSTALL.md) · [硬件与协议](HARDWARE.md)

## RC3 验收范围

用户在 Windows 上绕过 RC2 启动脚本问题后，已成功连接并操作实体 IZIS 棋盘。各项硬件测试仍需分别记录。RC3 本轮没有接入实体棋盘。

- [Windows 实测](https://github.com/pedante/IZIS-Open/actions/runs/49236073586)使用待发布的完整 ZIP。解压到含空格和中文的目录后，命令提示符、PowerShell 和系统“打开”操作均启动了安装程序。随后又在独立的 Windows 环境中[自动双击](https://github.com/pedante/IZIS-Open/actions/runs/49282980232/job/151630309507)资源管理器里解压出的 BAT 文件，核对完整路径和指针位置后，确认启动了 `guided.py`。此项为自动化测试。RC2 复现了命令被截断的问题，截断的文字与用户看到的 `se` 不同。
- Linux 用同一份 ZIP 完成安装、更新、中文修复、卸载和重装。卸载后证书、私钥、配对和配置文件的校验值保持一致。
- API 25 模拟器按 480 × 854 测试中英文和深浅主题。对局中换语言后能从设置回到原局，复盘变化位置保持不变。从 RC2 覆盖安装后，测试棋谱、加密测试数据和主题设置均保留，重启应用后仍为所选语言。
- 真实 KaTrain、KataGo 和模拟棋盘验证了落子、提子、纠错、重连、分析与保存。[发布后的 Windows 安装包复测](https://github.com/pedante/IZIS-Open/actions/runs/49236807873)也已通过。
- 电脑端安装程序分别用中英文菜单，通过模拟器本机隧道向 RC3 棋盘应用发送随机生成的 Read19 分析密钥、Read19 KaTrain 地址和 Kifubara 个人地址。每次均验证了临时证书指纹、配对电脑指纹、加密传输及安卓密钥库保护的数据回读。测试模拟了粘贴和人工核对步骤，未登录真实在线账号。

[详细记录和待测项目](../RELEASE.md) · [翻译维护](LOCALIZATION.md)

## 代码结构

- **棋盘端**。MainActivity 与 StudyUi 构建 Android 原生界面。TrainingService 管理前台硬件访问、请求与引擎连接。BoardHardware、PhysicalPosition 和 LedController 管理观察位置、纠错及 LED 应答。
- **棋谱和状态**。GoGame 记录云对局，GameStore 用应用私有目录与原子文件保存。StudyGame、StudyLibrary、HistoricalIndex 处理 SGF 树、笔记和索引。StudyReview 管理练习与临时变化。
- **电脑端**。UDP 只用于发现，TLS 校验证书并验证配对密钥。DesktopSession 校验会话归属、位置版本和操作 ID，再把请求交给 KaTrain。TouchPlay 安排搜索。独立复盘任务可与对局分开处理。
- **隐私**。配对与引擎凭据由 Android Keystore 保护。保留生产环境 FLAG_SECURE。日志、截图和问题报告应排除令牌、密钥、网络地址与私有棋谱。

## 构建与验证

使用 JDK 25、Android SDK Platform 37、Build Tools 36.0.0 和 platform-tools。配置 JAVA_HOME 与 ANDROID_HOME，从 `smart-go/` 运行：

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug
adb devices -l
```

应用最低 API 25，包名为 `cn.izis.local.smartgo.dev`，上板须保留原厂启动器与原签名。需要覆盖安装时优先使用同版发行包内的安装脚本。开发安装命令为 `adb -s SERIAL install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk`。签名不符时停止并保留原有数据。

在一次性模拟器中安装对应测试 APK。可用 `adb -s SERIAL shell am instrument -w cn.izis.local.smartgo.dev.test/androidx.test.runner.AndroidJUnitRunner`。参数 `-e screens true` 把测试界面保存至私有目录。模拟串口服务只用于测试。真机复查传感器、灯光及退出后的原厂接管，并单独说明模拟和实物结果。

电脑端安装完毕后，在 `smart-go/desktop/` 用虚拟环境的 Python 安装 pytest 并运行 `python -m pytest -q tests`。Linux 下可用 `xvfb-run -a .venv/bin/python -u tests/service_virtual_proof.py` 验证配对 TLS 和真实 KataGo。Windows 工作流验证路径、ACL、装卸、登录注册及本地引擎。提交报告包含型号、软件版本、命令、实际结果，以及两种主题的截图。

## RC2 安装和配对

本版保留旧证书和凭据。发现消息仅提供候选地址、名称和公钥证书指纹。配对时，棋盘先提交绑定证书和随机数的哈希，收到电脑端的随机挑战后再公开本次随机数。双方各自算出八位数字。电脑端确认后才通过加密连接返回凭据，棋盘端核对确认后才用 Android Keystore 保存。拒绝、超时或数字不符时不要继续。详见[测试范围](../RELEASE.md)。本版尚未复测 M339 真机。

## 引导安装测试

以下为 RC1 历史记录，菜单编号以新版安装指南为准。

在仓库根目录运行 `python3 smart-go/package_installer.py`。脚本核对 `smart-go/artifacts/v<版本号>/` 下同版签名 APK，在其 `review/` 子目录生成完整 Setup 包、单独的电脑端 ZIP、APK 和校验文件。只收录指定程序、说明与许可，不打包运行目录、配对资料、开发环境或模型。

- **Linux x86-64** 在含空格和中文的目录完整安装，校验 KaTrain、模型和 KataGo，九路盘试下成功。另用空用户目录、独立登录设置和无设备的 ADB 服务测试，电脑端能完成安装，棋盘可稍后选 3 安装。两次都沿用主机系统和基础依赖。
- **M339 真机** 通过已授权的局域网连接，完整安装时用 apksigner 核对签名，单装棋盘端时用已知签名包的哈希核对。两次都是同版 1.0.0-rc.1 覆盖安装，均回读版本和安装包核对，24 份对局和加密凭据的哈希保持一致。尚未用 USB 实测，也不能据此推断首次安装和跨版本升级结果。
- **中断恢复** 叠加新版文件、选 4 更新、跳过棋盘、普通卸载、在重建环境时中断并重试。测试棋谱、配置、分析设置和配对文件均未改变。独立端口上用启动脚本通过局域网发现、认证启动和 KataGo 实际分析，运行中拒绝重复安装。原端口已有电脑端运行，菜单最后的立即启动选项只做了模拟测试。
- **自动验证** 电脑端 121 项通过，跳过 1 项需独立监听器的测试。缺依赖、未授权、离线、多设备、型号不符、缺原厂启动器、签名异常、取消、超时和回读异常等使用模拟输入。Linux 安装脚本通过 ShellCheck。
- **Windows x64** 托管 x64 环境中，从不含 APK 的源码目录运行新菜单，安装和更新通过。还验证了配对密钥权限、配对身份保留、登录启动项、卸载重装及引擎认证启动。仍需用解压后的完整安装包复测，并验证 Windows 到 M339 的实机连接。[详细记录](../RELEASE.md#guided-installer-review)

## 模拟器和数据

从仓库根目录创建 Python 虚拟环境并安装 `websockets==17.4`。运行 `hardware/simulator/izis_simulator_bridge.py`，浏览器打开 [模拟器](../../hardware/simulator/izis_simulator.html)，再启动 `hardware/simulator/izis_cmd_test.py`，选择 00 查询 STA，M 发送手动测试命令。桥接的 TCP 5000 监听所有网卡，WebSocket 8080 在本机；只在受控网络使用。命令行有当前棋盘端白名单之外的命令，日常试验留在模拟器。 [协议参考](PROTOCOL.md)

SGF 导出为 UTF-8，保留原始属性。笔记和本地分析使用扩展属性。屏幕复盘支持 2×2 至 25×25，实物复盘为 9、13、19 路。引擎可能另有限制。缺少规则时用日本规则分析。局面设置编辑开启新分析历史段。档案格式、各来源的边界和导入限制见 [棋谱来源](SOURCES.md)。

Read19 接受账号生成的分析密钥或 KaTrain WSS URL，URL 方式没有额度查询。Kifubara 使用账号的 WSS 地址，托管复盘另行确认。手机配置 HTTPS 页只保存一个服务，成功、取消或五分钟后关闭。先对照棋盘提供的指纹。保持令牌和配对信息私密。 [Read19](https://read19.com/en/developers) · [Kifubara](https://kifubara.app/katrain)

实机故障可用调试构建中的 `files/lighting-diagnostics.txt` 区分 Binder 写入完成、MCU 确认和解绑。按 [验收记录](../RELEASE.md) 单独记录实物效果。继续开发时使用实际签名、固定依赖与测试过的发布路径。第三方引擎、模型、在线服务和棋谱各自适用其许可和条款。 [项目许可](../../LICENSE) · [Human SL 许可](../../smart-go/desktop/HUMAN-SL-LICENSE.txt)
