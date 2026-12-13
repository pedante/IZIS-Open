# 应用界面简体中文评估

[English](../LOCALIZATION.md) · [中文文档](README.md)

建议在现有 APK 中增加 **System default / English / 简体中文**，使用 Android 标准字符串资源与现有 AppCompat 1.8.0。无需另建应用、重做界面或自建翻译框架。可以按功能分批处理，但要先把用于判断导航、棋局和通信的内部值与界面文案分开。棋盘应用的中文界面目前仍处于评估阶段。

## 当前文字分布

以 `064c186` 为基线，Android 资源里仅有应用名这一条字符串，没有复数资源和其它语言目录。粗略扫描 31 个生产 Kotlin/Java 文件中的多词引号内容，去除注释后得到 1,287 处、1,097 条不同内容。计数规则至少要有空白和两段长度不小于 2 的英文。这个办法会计入 SQL、HTML 与日志，漏掉单词按钮和部分模板。可先按数百条界面文案估算，实际搬到资源时核定。

| 位置 | 粗扫处数 | 需要处理的内容 |
| --- | ---: | --- |
| MainActivity | 315 | 主页、新棋局、选对手、菜单与弹窗、计分、设置、连接。菜单文字和页面英文名有时参与路由，先使用稳定的 ID 或状态值。 |
| StudyUi | 388 | 棋谱库、搜索和导入进度、分支、定式、复盘及分析。保存的布局值和来源标识保持兼容，显示时转换。 |
| TrainingService | 142 | 通知标题、Stop、会话状态、纠错、错误与教学反馈。服务用应用语言对应的资源上下文，通知 ID 和动作保持稳定。 |
| BoardHardware、BoardServiceClient、LedController、ClockButtons、PhysicalPosition、GoBoardView | 71 | 连接和失联提示、坐标输入、无障碍标签、实体棋局纠错。一些代码按 `Remove extra stone` 等前缀识别状态，要先让界面拿到结构化结果。诊断日志不必翻译。 |
| AnalysisDisplay、StudyAnalysis、Performance | 33 | 候选点、落子概率、归属、目差估计、胜率、失误和覆盖率。保持存储字段、引擎名和比较规则。 |
| StudySources、StudyLibrary、HistoricalIndex、StudyReview、StudyGame | 208 | 导入和解码错误、派生元数据、规则与提示。原棋谱的玩家、作者、注释和个人笔记不自动翻译。 |
| PhoneSetupServer | 25 | 临时 HTTPS 表单、提示和 `lang` 属性。页面使用棋盘所选语言，保持字段名、签名校验、输入转义和过期机制。 |
| 其余 | 105 | 连接状态、服务商错误、计分、系统选择器入口及较短的无障碍文案等。 |

安装程序测试版的菜单和主要提示已中英对照，依赖工具的报错仍可能是英文。上游 KaTrain 已有 `cn` 与 `tw` 翻译目录。先验证桌面端已有的简体中文选项与字体。棋盘端用得顺手后，建议再用既有翻译机制补本项目的 **Android pairing**、配对窗口、启动和恢复提示，以及其余安装提示。桌面语言独立选择。Android 应优先把稳定错误码映射为本地提示，旧电脑端或外部服务只有英文时可保留原始详情。工程日志、第三方原文和大段上游模块不必在首期翻译。

## 语言选择和旧系统兼容

在 **Settings** 增加 **Language**。**System default** 清除应用覆盖，跟随系统；选择 **English** 或 **简体中文** 则保留本应用的偏好。默认资源用英文，简体用 `values-b+zh+Hans` 等标准资源目录，显式语言使用 `en`、`zh-Hans`。系统是简体但未明确脚本（如 zh-CN 或 zh-SG）时、系统为繁体时、系统语言无翻译时，都要实测回退。

继续使用 `AppCompatDelegate.setApplicationLocales` 与 `LocaleListCompat`。Android 13 及以上配合应用语言配置，API 25 等旧系统由 AppCompat 保存所选值。非 Activity 的服务和通知可用 `ContextCompat.getContextForLanguage` 取对应资源，同时检查换语言后已有通知渠道的显示。切换可能重建 Activity。检查棋局、分析和配对能继续，必要时在适合的导航节点应用更改。切换语言不会提交着法、改棋谱或重新配对。 [Android 应用语言文档](https://developer.android.com/guide/topics/resources/app-languages) · [字符串本地化](https://developer.android.com/guide/topics/resources/localization)

用完整句子、占位符和 plurals。坐标 D4、专名、SGF 属性 RU/KM/RE、协议字节、保存键和规则枚举等不翻译。界面用本地数字格式，JSON/SGF 和持久化继续使用稳定格式。临时网页和桌面可各自选择显示语言。

## 建议用词

| 英文 | 简体中文 | 使用场景 |
| --- | --- | --- |
| Black to play / Pass / Resign | 轮到黑方 / 停一手 / 认输 | 停一手与复盘中的跳过要区分。 |
| Komi / Fixed handicap / Even game | 贴目 / 固定让子 / 分先 | 选项可用让二子至让九子。 |
| Capture / Restore / Wrong color | 提子 / 放回 / 棋子颜色不符 | 明确坐标，如“放回 D4 的黑子”。 |
| Undo / Previous / Unfinished Games | 悔棋 / 上一手 / 未完棋局 | “悔棋”用于改对弈记录，“上一手”用于复盘。 |
| Library / SGF / Variation / Main line | 棋谱库 / SGF 棋谱 / 变化 / 主线 | 变着用于相对主线的另一选点。 |
| Joseki / Guided / Guess | 定式 / 引导 / 猜下一手 | Josekipedia 保持原名。 |
| Candidate / Policy / Quality / Visit | 候选点 / 落子概率 / 着法质量 / 搜索访问次数 | Policy 指搜索前的先验偏好，不是胜率。短标签可写“64 次访问”。 |
| Territory / Ownership / Influence | 实地 / 归属估计 / 外势 | 归属是逐点估计。实地是稳固地盘或对应风格。外势是向外发展的力量。 |
| Estimated lead / Recorded result / Score game | 预计领先 / 记录赛果 / 终局计分 | 可用“目差估计”。按规则区别数目与数子。W+2.5 等正式 SGF 结果原样保留。 |
| Human-like / Historical Pro / KataJigo | 拟人风格 / 历史棋风 / KataJigo | 说明时代档位及追求半目胜的方式，模型名不动。 |
| Pairing key / Certificate fingerprint | 配对密钥 / 证书指纹 | 保留完整数值，避免遮挡和不必要的换行。 |

## 工期与验证

初步估计一名开发者需 **8–14 个工作日**，其中稳定 UI 和数据边界约 1–2 天，分块抽取和翻译约 4–7 天，双主题和真实棋盘验证约 3–5 天。需要熟悉围棋的中文读者参与校对。电脑端本项目自有的配对、恢复界面和安装提示可另排 1–3 天。无需重构 UI 框架，但不能只替换显示文案而忽略内部逻辑。

- 仪器测试有 44 处调用 `withText`、`withContentDescription` 或 `withHint`，很多匹配英文。动作优先使用稳定 ID 或从资源取得文字，另保留验证译文的断言。两种语言跑棋谱导入导出、笔记和保存结果。
- 在实际 M339 的 480 × 854 屏幕密度、浅色和深色及较大字体下查看长提示、连接弹窗、计分、19 路坐标、中文与英文混排、底部操作区、筛选和键盘。检查读屏可读性。
- 在 API 25 和新版本模拟器上切换三种语言后重启，测试 Activity 重建、配对、分析中的切换、通知和续局。核对未重复启动引擎、改棋局 ID 或提交着法。
- 真机验证落子、颜色错误、提子、让子、教学、悔棋、续局、计分、灯光及四个按键，随后切回原厂软件。检查 SGF、TLS 请求和串口帧不随语言变化。
- 手机临时页面测试两种语言、过期、输入校验、指纹和有效配对。分别配对旧版和新版电脑端，检查英文错误回退以及秘密信息不会进入日志。
