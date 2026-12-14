# IZIS Open · 在隐智电子棋盘上下棋

<img src="../../branding/izis-open.svg" alt="木纹棋盘上的黑子" width="104" align="right">

**Play · Learn · Analyze** · 对弈、学习、分析

隐智电子棋盘可以摆真棋子，也能识别交叉点上的黑白棋子，在棋盘上亮灯指路。我们想把这套硬件用起来：下棋时还是面对一盘真棋，旁边的电脑负责算棋，棋谱和分析留在屏幕上，落子时不用在屏幕上再点一遍。

**IZIS Open Go** 装在棋盘上，**IZIS Open Companion** 装在电脑上。你落下一颗棋子，棋盘识别后把局面交给电脑上的 KataGo。AI 算出应手，棋盘会在对应点位亮灯，屏幕也会提示坐标。按提示把棋子放上去，就可以继续。也可以导入棋谱跟摆、猜下一手、查定式，或者试一试 AI 给出的变化。

这是围棋与电子棋盘爱好者维护的独立开源项目，实测型号为 **UniWin M339**。原厂启动器继续管理传感器和灯，应用退出时只释放自己的连接，所以原厂软件可以保留。串口命令由棋盘端检查和发送。应用限制亮度和每次更新的点数，一般只更新变化的点，按节奏发送并等待 MCU 回应。电脑端不能通过配对接口直接发串口命令。实物的电气和散热上限尚未测定。 [硬件说明](HARDWARE.md)

<img src="../presentation/screens/dark-setup.png" width="235" alt="深色的新棋局设置"> <img src="../../smart-go/screens/library/light-grid.png" width="235" alt="浅色的历史棋谱网格">

## 从哪里开始

| 想做什么 | 去哪里看 |
| --- | --- |
| 安装、配对、下一盘棋 | [安装与电脑端指南](INSTALL.md) |
| 查对弈、教学、定式、复盘和棋谱操作 | [使用手册](PLAYER.md) · [实物棋盘体验](../presentation/SHOWCASE.zh-CN.md) · [功能索引](FEATURES.md) · [棋谱来源](SOURCES.md) |
| 看传感器、串口和灯光怎么工作 | [硬件说明](HARDWARE.md) · [协议与具体限制](PROTOCOL.md) |
| 构建和调试 | [开发指南](DEVELOP.md) |
| 维护中英文界面 | [翻译指南](LOCALIZATION.md) |
| 查看验收和后续计划 | [研究与验收](#研究与验收) · [1.1 版设想](../ROADMAP.md) · [许可与来源](../NOTICES.md) |

**从 RC3 或更早版本升级？** RC4 已启用正式签名。卸载前请阅读[一次性迁移说明](INSTALL.md#一次性迁移)。

请下载 [1.0 RC4 完整测试包](https://github.com/pedante/IZIS-Open/releases/tag/v1.0.0-rc.4)，内含 Windows 和 Linux 安装程序及配套棋盘应用。 [公开下载](https://github.com/pedante/IZIS-Open/releases) · [English](../../README.md)

## 研究与验收

RC4 已使用正式密钥签名，等待 M339 实测。此前 RC3 已在 Windows 托管环境、Linux 和 API 25 模拟器上测试。此前从 Windows 连接实体棋盘使用的是经过临时处理的 RC2。RC3 尚未在 M339 上验收。实机升级、灯光、按键、原厂应用接管和真实账号连接仍需验证。[当前验收记录](../RELEASE.md) · [历史技术记录](../HISTORY.md)

本项目由社区独立开发，未经原厂背书。欢迎提交问题或小范围改进，请说明版本、平台、复现步骤和测试环境，隐去账号、密钥、网络地址及私人棋谱。
