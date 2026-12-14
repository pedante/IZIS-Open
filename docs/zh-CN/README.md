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
| 评估应用界面中文化 | [简体中文本地化评估](LOCALIZATION.md) |
| 了解实测范围、找演示素材 | [研究与验收](#研究与验收) · [演示分镜及拍摄要求](../presentation/MEDIA.zh-CN.md) |

请下载 [1.0 RC2 完整测试包](https://github.com/pedante/IZIS-Open/releases/tag/v1.0.0-rc.2)，内含 Windows 和 Linux 安装程序及配套棋盘应用。 [公开下载](https://github.com/pedante/IZIS-Open/releases) · [English](../../README.md)

## 研究与验收

当前候选版在 API 25 模拟器通过干净安装，在 M339 通过同签名原地升级，24 份原有棋局文件和加密凭据校验一致。Linux 实测了安装、更新、启动与卸载，Windows x64 在托管虚拟机通过安装、登录项注册和移除、重装及引擎启动。实际 Windows 电脑到 M339 的局域网联动仍待验证。退出清灯已收到 MCU 确认并返回原厂启动器。灯光实际可辨性、按键覆盖及原厂围棋接管后的实物识别仍有待验收。 [当前验收记录](../RELEASE.md)

早期记录保留各自的版本名、实测条件与已发现的问题。历史棋谱大库的 97,874 局是在模拟器测试，M339 的滚动样本是另一项测试。普通 Android 研究已归档，当前面向隐智实体棋盘。 [历史技术记录](../HISTORY.md) · [棋谱库测试和截图](../../smart-go/screens/library/README.md) · [普通 Android 评估](../../smart-go/ANDROID-EDITION.md)
