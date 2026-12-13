# IZIS Open Go 使用手册

[English](../../smart-go/MANUAL.md) · [安装](INSTALL.md) · [功能清单](FEATURES.md)

<img src="../presentation/screens/dark-home.png" width="240" alt="深色主页"> <img src="../presentation/screens/light-setup.png" width="240" alt="浅色新棋局设置">

界面目前使用英文。下文保留按钮原名，便于在屏幕上找到对应操作。

## 实体对弈

1. 启动电脑端。退出原厂棋局，清空棋盘。选择 **New Game → 9×9 → Local Computer → KaTrain**，选一个合适的段级位，例如 7k。选 **Black → Start game**。
2. 首次连接需选电脑、核对指纹并输入配对密钥。棋盘同步后摆一颗黑子。等待 AI 给出白子位置，按灯光与坐标补上白子。遇到提子或误摆时按文字提示操作，等待同步。
3. **Undo** 悔棋、**Pass** 停一手、**Resign** 认输。双方停一手后选 **Score game**，标记死子和公气，检查规则、贴目与结果后确认。
4. 暂停时选棋局菜单中的 **Save and leave**。主页 **Continue Game** 继续最近棋局，**Unfinished Games** 选择其他棋局。使用原来的 AI 服务，按提示复原棋子并确认轮到哪一方。
5. 退出时从主页按返回键并选择 **Exit**。等待灯光清理、返回原厂启动器，再打开原厂棋局。

### 对手、教学与让子

KataGo 提供 **Standard** 和 **Reduced search**。KaTrain 的 **Playing style** 可选标准段级位、人类风格、历史年代、简明、实地、外势及 KataJigo（追求半目胜）。标准标定约为 15k 至 3d。Human SL 档位约从 20k 至 9d；历史档案表示风格年代。**AI playing speed** 改变后续 AI 搜索。**Analysis depth** 独立控制复盘访次。

**Teaching → Interactive** 可重下或保留标记的着法。**Feedback only** 只提示，**Review afterward** 让对弈不中断。失误阈值越大，触发越少。复盘报告可另行请求完整分析。在支持的本地棋局里打开 **Game options → Handicap** 设置二至九子，核对规则、贴目（让子默认 0.5）并按提示摆子。设置完成后白先。

## 棋谱库与复盘

选择 **My Games**、**Historical** 或 **Favorites**。右上角可切换 **Compact list**、**Thumbnails** 与 **Grid**。筛选、排序、搜索及分页在切换布局时保留。点击棋谱或缩略图可打开详情；同一棋谱的多个来源可在组内选择。缩略图使用本地终局或保存位置。仅在线条目用方格占位。

| 紧凑 | 缩略图 | 网格 |
| --- | --- | --- |
| <img src="../../smart-go/screens/library/dark-compact.png" width="180" alt="棋谱紧凑列表"> | <img src="../../smart-go/screens/library/dark-list.png" width="180" alt="带缩略图的列表"> | <img src="../../smart-go/screens/library/light-grid.png" width="180" alt="浅色棋谱网格"> |

进入 **Historical → Sources** 可选来源、导入有权使用的 SGF 或支持的压缩包。大型导入需要时间。详情中的 **Review game** 打开复盘，**Export SGF** 导出棋谱。**Browse** 自由浏览，**Guided** 给出下一手，**Guess** 先隐藏答案。可选择 **Board synchronization**，用实体棋盘跟摆。**Notes** 添加个人笔记。变着离开前显式保存。

### AI 与练习

- **Analyze** 可分析当前点或整条主线，选择已配置的引擎。看覆盖率，必要时取消或保存分析。整局可能消耗在线额度。
- **Regional analysis** 在局面上选两个对角点，**Analyze region** 限制候选点区域，保留整局上下文，**Clear and return** 返回。
- **Show AI review** 提供候选、策略、归属等图层。选候选 **Sequence** 可逐步或动画查看。**Play on board** 灯光引导摆变化。提子后再同步，遇停一手按 **Next**。**Return** 返回，可把有用变化保存在个人分支。
- **Game performance** 按分析覆盖率检查双方表现。前五候选与 KaTrain 认可点是不同指标。后者包括第一候选以及前五中损失小于半目的选项。点失误可回到前一手，**Practice** 练习。`Play vs AI from here` 从此处进入练习分支，放弃分支可回原局面。

## 定式练习

打开 **Josekipedia**，从空棋盘或已保存局面开始。**Continuations** 依来源顺序显示包括停一手的分支。绿为理想、蓝为好、红为坏、琥珀色为陷阱、白为疑问。星标强调符合条件的首个理想点，缺少理想点时强调首个好点。超过十二个提示可用 **Board lights** 翻页。停一手不亮灯。可先读局面说明，点引用坐标只作临时提示。**Guess** 隐藏提示。已缓存局面可以离线打开，新节点和在线译文依赖网络。

## 显示、无障碍与隐私

在 **Settings** 中切换浅色或深色、Night / Normal / Daylight 亮度、分析深度和自动确认。灯光颜色及亮度受环境影响，以屏幕坐标和文字辅助判断。在可选择交叉点的棋盘上，键盘或辅助功能激活控件后可输入 E5 等坐标，字母跳过 I。

**Connections** 中可配置本地电脑、Read19 和实验性 Kifubara。手机设置页是临时 HTTPS 服务，使用前从棋盘核对指纹。云分析会发送所需的局面数据，托管复盘在确认后上传棋谱及备注。失败的着法可能已经到达电脑端，重连后先检查局面再操作。
