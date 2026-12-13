# Simplified Chinese interface assessment

[简体中文](zh-CN/LOCALIZATION.md) · [Documentation index](README.md)

**Recommendation:** use the existing Android app and standard resources. The app already uses native views and AppCompat 1.8.0. No new APK, module, screen or localization framework is needed. The work fits into small changes by screen, but the extraction touches much of the interface. An important first step is to separate translated labels from values that decide navigation, gameplay, storage or protocol behavior. This is a proposal for review. The documentation revision changes no application strings.

## How much text is hardcoded?

At baseline `064c186`, the Android resource scan found **one** `<string>`, the app name, **zero** plurals and no localized values directory. The following scan is a rough inventory, not a count of strings to translate. Across the 31 production Kotlin/Java files, it counted **1,287** occurrences of quoted segments containing whitespace and at least two ASCII letter runs of two or more characters, after excluding comment tokens. There were **1,097** unique matching segments. The scan includes SQL, logs and HTML blocks and misses one-word labels and pieces of some Kotlin templates. The cost estimate assumes hundreds of player-facing labels and messages. Confirm the final resource count during extraction.

| Group | Heuristic occurrences | Translate and test |
| --- | ---: | --- |
| `MainActivity.kt` | 315 | Home, match, new game, menu and dialog labels, game options, scoring, settings and pairing. A few navigation strings double as page keys. Menu actions currently use `item.title.toString()`. Give actions stable IDs before translating titles. |
| `StudyUi.kt` | 388 | Library tabs, search, archive import progress, labels, notes, branch/review controls, analysis and errors. Keep saved layout names and source identifiers stable, map them to resources at display. |
| `TrainingService.kt` | 142 | Notification channel name, foreground notification and Stop action, session state, error and teaching notices. Use a locale-aware resource context outside the activity. Keep channel ID and notification intents stable. |
| Board and view classes | 71 | Hardware availability, position and capture corrections, connection recovery, content descriptions and keyboard coordinate picker. Separate message meaning from diagnostics. For example, match UI counts guidance lines beginning with `Remove extra stone`, and Review checks a text prefix for a status. Convert those decisions to structured data or stable codes first. |
| Analysis and performance | 33 | Best / Policy / Quality / Ownership, engine labels, scored moves, percentages, coverage, mistake thresholds. Localize presentation without changing selector keys, stored engine labels or comparisons. |
| Library and review data classes | 208 | Import errors and generated metadata, rules labels, provider-adapted explanations and correction messages. Leave SGF property names, user text, source attribution and downloaded commentary intact. Review language can differ from app language. |
| `PhoneSetupServer.kt` | 25 | Temporary HTTPS HTML page, field labels, success/error replies and `lang` attribute. Pass the chosen language into the renderer. Preserve field names, TLS, escaping, session lifetime and validation. Browser locale may differ from the board's. |
| Remaining files | 105 | Provider status and errors in `Connections.kt`, rules/scoring, permissions/picker text, accessibility hints and other smaller areas. |

On the companion, the pinned KaTrain tree already has `cn` and `tw` catalogs. Check the existing Simplified Chinese choice and font rendering. The review installer now pairs English and Simplified Chinese in its menu and key prompts. Its dependency diagnostics can still appear in English. The IZIS extension buttons, pairing popup, CLI and some server errors are English. Use upstream translation support for the upstream UI. Localize the small IZIS-specific pairing and recovery surfaces after the board UI has settled. Keep developer logs stable and retain raw upstream messages as optional diagnostic details. For error handling, Android should map stable outcomes to local messages when possible, while accepting older English-only companion replies. Avoid translating the entire fork or coupling the two devices' language settings.

## Language choice and API 25

Put **Language** in Settings with **System default**, **English** and **简体中文**. System default clears the app locale. Start with English as unqualified resources and a Simplified Chinese resource set such as `values-b+zh+Hans`. Use `en` and `zh-Hans` as explicit choices, and confirm resolution for `zh-CN`, `zh-SG` and Traditional Chinese on API 25 and modern Android. If the OS language has no matching translation, expect English fallback. The board setting is local to the app and independent of records, provider and desktop language.

Use `AppCompatDelegate.setApplicationLocales` with `LocaleListCompat`, the built-in app locale storage for pre-33, and resource locale configuration on Android 13 and later. Check handling of first launch, settings changes, cold restart and upgrade. On API 25, the AppCompat activity sees the app locale. Services and non-activity code can resolve UI text through `ContextCompat.getContextForLanguage`, including new foreground notification text. Check the existing channel on language change as well as a fresh install. Prefer applying a requested change at a safe navigation point, or verify recreation keeps the live session, revision, connection and state. No language switch should submit a move or reset a game. [Android per-app language guide](https://developer.android.com/guide/topics/resources/app-languages) · [Android resource localization](https://developer.android.com/guide/topics/resources/localization) · [AndroidX context for the app language](https://developer.android.com/reference/androidx/core/content/ContextCompat#getContextForLanguage(android.content.Context))

Use standard `getString`, formatted strings and plurals. Pass display values into complete translated phrases. Avoid concatenating translated fragments or changing logic based on translated strings. Leave coordinates like D4, engine names, wire bytes, rules keys, SGF identifiers (`RU`, `KM`, `RE`), pairing fields, port numbers, saved preferences and protocol enum values unchanged. Use locale formatting at the display boundary and `Locale.ROOT` for JSON, SGF and serialized keys. Browser pages and the companion can follow their own display rules.

## Terminology to agree before translation

| English | Suggested Simplified Chinese | Use |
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

## Sequence and effort

1. **Prepare the boundaries, 1–2 days.** Inventory resources; separate page/menu actions, persisted keys and text-based correction checks; wire the locale choice into activity and service contexts.
2. **Translate in feature groups, 4–7 days.** Start with Home, connections and Match, then Library, analysis, review, board guidance, notifications, and the temporary phone setup page. Have a Simplified Chinese Go player review the full flows.
3. **Fit and verify, 3–5 days.** Allow time for screen-reader labels, mixed Chinese/Latin layout, app recreation, and physical checks. Optional companion extension and remaining installer translation adds roughly 1–3 days after checking upstream UI and fonts.

These ranges are estimates for one developer with an available reviewer and M339. They exclude finding hardware and release approval.

## Required regression checks

- The source scan found **44** calls to `withText`, `withContentDescription` or `withHint` in instrumentation. Many use literal English. Use stable IDs or resource-resolved expectations for navigation and actions, plus a small intentional set of assertions for translated copy. Keep the existing English flows and rerun them under Simplified Chinese. Check SGF import/export, notes and results in both languages and across upgrade.
- Capture the real 480 × 854 view in both themes at M339 density and with larger fonts. Check the match status dock, provider buttons, spinner choices, score entry, 19×19 coordinate picker, keyboards, long corrections, Library rows, ellipsized menus and dialog actions. Test screen-reader announcements for turn and correction changes. A short translation still needs an on-device check.
- On API 25 and a recent emulator, test System default, English and 简体中文, then process death and restart. Switch during Settings in a saved or active match, while pairing and while an analysis runs. Verify routing, a single local session, history, sequence IDs, notification action, locale and recovered position.
- On the M339 verify real placements, wrong-color correction, captures, undo, handicap, teaching, save/continue, scoring, LED overlays, all four shortcuts, and clean return to the stock app. Audit packets and stored fields for language-independent values. Keep this regression distinct from optical/electrical acceptance.
- Open the temporary phone page in both languages and test incorrect and expiring links, discovery, TLS fingerprint display and successful private pairing. Check a current and older companion, especially English-only error responses. Verify downstream messages and logs omit secrets.
