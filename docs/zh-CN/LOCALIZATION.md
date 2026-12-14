# 维护 IZIS Open Go 中英文界面

[English](../LOCALIZATION.md) · [截图和语言设置](INSTALL.md)

RC3 只有一个 APK。AppCompat 会记住语言选择。默认跟随系统，系统语言不受支持时使用英文。首页、设置、对局、棋盘摆子提示、教学、复盘、棋谱库、分析、定式研习、连接和临时设置网页都使用安卓字符串资源。两套资源各有 1,013 个对应条目。自动检查只能核对条目和占位符，措辞、排版和遗漏的硬编码文字还需人工检查。

## 修改界面文字

1. 在[英文资源](../../smart-go/app/src/main/res/values/strings.xml)和[简体中文资源](../../smart-go/app/src/main/res/values-b+zh+Hans/strings.xml)中修改同名条目。尽量用完整句子。用 `%1$d`、`%2$s` 等带序号的占位符。格式化字符串里的百分号写成 `%%`。
2. 界面用当前语言读取资源，服务使用 `ContextCompat.getContextForLanguage`。临时网页跟随棋盘语言，输出 HTML 前做转义。页面、菜单动作、状态判断、摆子纠错、存储值、通信字段和 SGF 独立于界面语言。不要把安卓资源编号写入存档。
3. 在仓库根目录运行 `python3 smart-go/check_translations.py`。进入 `smart-go` 后运行 `./gradlew :app:testDebugUnitTest :app:lintDebug`。在 API 25 模拟器上用不含私人数据的测试配置，为 `TrainingDeviceTest.smallScreenSetup` 传入 `screens=true`，核对两种语言和两种主题下的文字顺序与布局。
4. 电脑端自有提示用 `tr(en, zh)` 并列维护。新配置沿用 KaTrain 自带的 `cn` 或 `en` 语言包，更新时保留已有设置。

保留用户笔记、姓名、原文解说、SGF、来源和服务商字段。Josekipedia 有译文时可用原有翻译功能查看。KaTrain、安卓系统弹窗、依赖工具、旧电脑端返回的信息以及部分诊断和解析错误仍可能显示英文。[测试记录与待验项目](../RELEASE.md)。

## 围棋用词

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
