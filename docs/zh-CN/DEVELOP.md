# 开发和测试 IZIS Open

[English](../../smart-go/README.md) · [用户安装](INSTALL.md) · [硬件与协议](HARDWARE.md)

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

## 棋谱、来源和服务

SGF 导出为 UTF-8，保留原始属性。笔记和本地分析使用扩展属性。屏幕复盘支持 2×2 至 25×25，实物复盘为 9、13、19 路。引擎可能另有限制。缺少规则时用日本规则分析。局面设置编辑开启新分析历史段。

- **历史棋谱**。CWI 支持目录索引与压缩包导入，在线条目打开时下载。保存、收藏或编辑可保留离线版本。版本归组后可选注释不同的来源。GoGoD/ELF 可按 ID 取单局；记录已有的 ELF 分析与新分析分开。OGS 用数字用户 ID 加载公开历史，野狐棋谱可用 SGF 导入。
- **压缩包限制**。支持 CWI ZIP、tar.gz 以及用户提供的 GoGoD ZIP，最多 200,000 个条目、每包展开 512 MiB、每份 SGF 最大 12 MiB。导入显示进度并可取消。APK 不内置历史棋谱。
- **在线分析**。Read19 接受账号生成的分析密钥或 KaTrain WSS URL，URL 方式没有额度查询。Kifubara 使用账号的 WSS 地址，托管复盘另行确认。手机配置 HTTPS 页只保存一个服务，成功、取消或五分钟后关闭。先对照棋盘提供的指纹。保持令牌和配对信息私密。
- **搜索深度**。Fast、Balanced、Deep 分别最多 64、160、400 次访问。默认按需。每手分析可能增加在线配额消耗。AI 应手及教学可发出对弈所需的分析。

继续开发时使用实际签名、固定依赖与测试过的发布路径。第三方引擎、模型、在线服务和棋谱各自适用其许可和条款。 [项目许可](../../LICENSE) · [Human SL 许可](../../smart-go/desktop/HUMAN-SL-LICENSE.txt)
