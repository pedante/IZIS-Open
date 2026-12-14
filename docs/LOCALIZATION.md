# Translating IZIS Open Go

[简体中文](zh-CN/LOCALIZATION.md) · [Screenshots and language selection](../smart-go/desktop/QUICKSTART.md)

RC3 ships one APK. AppCompat stores the language choice. The default follows Android, with English as the fallback. Home, Settings, match controls, physical instructions, teaching, review, library, analysis, Josekipedia navigation, connections and private setup pages use Android resources. The catalog check covers 1,013 matching IDs. It measures resource parity. It cannot detect every hardcoded message or judge wording and fit.

## Changing a label

1. Edit the same key in [English](../smart-go/app/src/main/res/values/strings.xml) and [Simplified Chinese](../smart-go/app/src/main/res/values-b+zh+Hans/strings.xml). Use complete messages and numbered placeholders such as `%1$d` and `%2$s`. Use `%%` for a literal percent in a formatted string.
2. Resolve the resource in the current UI context. Services use `ContextCompat.getContextForLanguage`. The phone form uses the board language and escapes rendered values. Keep routes, menu actions, state, correction codes, stored values, protocol keys and SGF independent of display text. Never persist numeric Android resource IDs.
3. Run `python3 smart-go/check_translations.py` from the repository root. In `smart-go`, run `./gradlew :app:testDebugUnitTest :app:lintDebug`. Verify reordered arguments and compact layouts in both themes. The API 25 emulator test `TrainingDeviceTest.smallScreenSetup` takes the instrumentation argument `screens=true`. Use a clean, offline test profile with no private records.
4. For our desktop prompts keep the translations together in `tr(en, zh)`. New profiles use KaTrain’s own `cn` or `en` catalog. Preserve the existing profile when updating.

User notes, names, original commentary, SGF, source attribution and provider fields stay intact. Use Josekipedia’s existing translation action for available source translations. Upstream KaTrain, Android system dialogs, dependency output, older desktop replies and some diagnostic or parser failures may use their own language. [Acceptance and remaining checks](RELEASE.md).

## Go terminology

| English | Simplified Chinese | Use |
| --- | --- | --- |
| Play / Black to play / Pass | 对弈 / 黑方落子 / 停一手 | Use 轮到黑方 in a turn prompt. |
| Komi / Fixed handicap / Even game | 贴目 / 固定让子 / 分先 | Use 让二子 through 让九子 for choices. |
| Capture / Restore / Wrong color | 提子 / 放回 / 棋子颜色不符 | Give the exact coordinate, for example 放回 D4 的黑子. |
| Undo / Resign / Unfinished Games | 悔棋 / 认输 / 未完棋局 | In Review, use 上一手 for navigation instead of 悔棋. |
| Move / Estimated move loss / Visit | 着法 or 一手 / 预计损失 / 搜索访问次数 | A compact label can be 64 次访问 with a more explicit caption. |
| Library / SGF / Variation / Main line | 棋谱库 / SGF 棋谱 / 变化 / 主线 | Use 变着 for an alternative move. Keep local titles and notes verbatim. |
| Joseki / Guided / Guess | 定式 / 引导 / 猜下一手 | Josekipedia remains the source name. |
| Candidate / Policy / Quality | 候选点 / 落子概率 / 着法质量 | Policy is the engine's prior distribution. Keep it separate from 胜率. |
| Territory / Ownership / Influence | 实地 / 归属估计 / 外势 | 实地 as a playing style or secured points. 归属 estimates control point by point. 外势 is outside strength. |
| Estimated lead / Recorded result / Score game | 预计领先 / 记录赛果 / 终局计分 | Use 目差估计 where appropriate. Differentiate 数目 under territory rules and 数子 under area rules. Preserve the formal SGF result notation such as `W+2.5`. |
| Human-like / Historical Pro / KataJigo | 拟人风格 / 历史棋风 / KataJigo | Explain the era profile and half-point target in descriptions. Preserve proper names and model labels. |
| Pairing key / Certificate fingerprint | 配对密钥 / 证书指纹 | Keep the hex and key exact and avoid wrapping that obscures a value. |
