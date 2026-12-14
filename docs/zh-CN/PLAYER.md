# 用 IZIS Open Go 对弈和复盘

[English](../../smart-go/MANUAL.md) · [安装与配对](INSTALL.md) · [棋谱来源](SOURCES.md)

现在的界面为英文，下文保留按钮原名，便于对照。

## 和 AI 下一盘

选 **New Game**、棋盘大小和 **AI provider**。第一盘可以尝试 9 路的 **Local Computer**。先启动电脑端、退出原厂棋局并清空棋盘，包括边框外的棋子。**Read19** 或实验性的 **Kifubara** 需要先配置在线服务，不必启动本地电脑端。

轮到你时放下一颗棋子，等识别稳定。AI 给出应手后，按坐标和灯光摆上那颗棋子。对弈中绿灯提示摆黑子，白灯提示摆白子。小棋盘外圈的绿灯是边界。提掉被吃的棋子，其他误摆或缺子按屏幕提示复原。

**Undo** 悔棋、**Pass** 停一手、**Resign** 认输。悔棋后要把实体局面摆回去。双方停一手后，局面同步时选 **Score game**，标死子和需要标记的中立点，再核对规则、贴目和结果。AI 的目差估计不改变正式赛果。

<img src="../presentation/screens/dark-setup.png" width="235" alt="深色对弈设置"> <img src="../../smart-go/screens/light-options.png" width="235" alt="浅色规则和贴目设置">

### 选对手、教学或让子

KataGo 的 **Standard** 用正常搜索，**Reduced search** 限制预算。在线对局提供 KataGo 棋力选项。本地 **KaTrain → Playing style** 才有以下风格：

| 选项 | 大致特点 |
| --- | --- |
| Standard | 标定档位约 15k 至 3d，可改用不分段级的强度。超出标定档的段级位需要 Human SL。 |
| Human-like / Historical Pro | 拟人段级位约从 20k 至 9d，或选择历史时代。两者都需要 Human SL 模型。 |
| Simple / Territory / Influence | 偏简明、偏实地、偏外势。 |
| KataJigo | 尝试赢半目。 |

支持的本地对局中，棋局菜单里的 **AI playing speed** 改变后续 AI 应手的搜索预算。**Analysis depth** 独立控制复盘访次。**Game options → Handicap** 可设置固定让二至九子，空盘开局后按灯摆好，白先。让子默认贴目从 0.5 开始，可按规则调整。

本地 KaTrain 的 **Teaching → Interactive** 提示可重下或选择 **Keep my move**。**Feedback only** 只提示，**Review afterward** 让对弈连续进行。**Mistake threshold** 越大，提示越少。复盘或赛后有数据时打开 **Game performance**，先看分析覆盖再比较双方。Top 5 指前五候选，KaTrain 认可点包括第一候选以及前五中损失小于半目的选项。点失误可回到前一手，用 **Practice** 再试。

## 保存、续局与退出

棋局菜单里的 **Save and leave** 保存后回主页。**Continue Game** 打开最近一局，**Unfinished Games** 选择其他棋局。续局仍用原来的电脑端配置或在线服务。先复原实体棋子，再确认轮到哪一方。导入棋谱可以复盘和演练变化，并不会自动变成一盘可续下的对局。

用主页返回键和 **Exit** 退出，等灯光清理并回到启动器再开原厂围棋。若提示清理未确认或灯还亮着，先检查连接。

## 打理棋谱库

**My Games** 是自己的棋谱，**Historical** 是历史棋谱，**Favorites** 是收藏。可在 **All Games** 配合搜索和筛选查找。右上角在 **Compact list**、**Thumbnails** 和 **Grid** 间切换，保留当前集合、筛选与页码。缩略图显示终局或保存位置，仅在线记录先显示占位方格。

<img src="../../smart-go/screens/library/dark-list.png" width="235" alt="深色棋谱缩略图列表"> <img src="../../smart-go/screens/library/light-grid.png" width="235" alt="浅色棋谱网格">

从 **Sources** 导入 SGF，选择 **I played** 加入自己的棋谱。已有记录可用 **Add to My Games**，在详情里收藏、重命名或 **Export SGF**。同一棋谱如有不同来源，可在组内选择带相应注释的版本。要移除自己的一局前，先确认是否需要备份。这些棋谱来自各来源或个人文件，访问与转载权限需分别核对。 [CWI、GoGoD/ELF、OGS、野狐和导入限制](SOURCES.md)

## 复盘与定式

在棋谱详情打开 **Review game**。**Browse** 自由浏览，**Guided** 显示下一手，**Guess** 先隐藏，想看时按 **Hint**。用进度条或 **Continuations** 切换局面和分支。复盘菜单里的 **Board synchronization** 可切换实体同步或 **Touchscreen only**。实体跟摆时先恢复目标局面。普通引导下，绿灯是黑，白灯是白。若按占位而非颜色同步，界面可能要求 **Confirm colors**。

主页 **Josekipedia** 可从 **Explore Josekipedia** 开始，或选 **Continue Josekipedia study** 接着看。读说明后再尝试一手。这里的灯色另有含义：绿理想，蓝好，红坏，琥珀色是陷阱，白色是疑问。星标强调符合条件的首个理想点，无理想点时强调首个好点。**Board lights** 可翻页，停一手不亮灯。引用坐标可暂时高亮，不会代你落子。已缓存节点可离线查看，新节点和在线译文依赖网络。

## 看分析、试变化

复盘中的 **Analyze** 可分析当前局面、整条主线或局部。局部分析用 **Regional analysis** 选两个对角点，再用 **Analyze region** 在保留全局上下文的情况下限制候选区域，需要本地 KataGo。整局分析会花时间，在线额度也会随之消耗。需要时用 **Cancel analysis** 或 **Save generated analysis**。本地棋谱和已保存的分析可以离线查看。

**Show AI review** 打开当前局面的分析。候选点是搜索过的着法，Policy 是搜索前的落子倾向，Ownership 估计各点最终归属，胜率和预计领先都不是正式赛果。点击候选后选 **Sequence**，可逐手或动画查看。同步时用 **Play on board** 跟摆，提子后继续，停一手用屏幕按钮。**Return** 返回原局面。要保留自己的变化，请明确保存草稿。**Play vs AI from here** 从当前位置开 AI 练习分支，可返回复盘、继续编辑，也可放弃分支。**Notes** 保存个人笔记。

## 按键、灯光与确认

| 实体按键 | 对弈中的分析 | 常用提示 |
| --- | --- | --- |
| 白方长按 | Best | 最多四个红色候选点 |
| 白方短按 | Policy | 蓝色深浅表示落子倾向 |
| 黑方短按 | Quality | 绿、琥珀、红表示搜索后的着法损失 |
| 黑方长按 | Ownership | 用绿、白提示较有把握的归属点 |

按键功能固定，重复同样操作可关闭该图层。停一手、悔棋用屏幕按钮。不同场景灯色含义不同，看不清时以屏幕文字和坐标为准。在 **Settings → LED brightness** 选 Night、Normal 或 Daylight。**Light** 和 **Dark** 只改屏幕主题。关闭 **Submit stable human moves automatically** 后，用 **Game menu → Confirm move** 或 **Settings → Confirm physical move**。支持选点的触屏棋盘可通过键盘或无障碍点击打开坐标输入，输入 E5 等坐标，字母跳过 I。

## 配置在线引擎

在 **Connections** 选 **Find my computer** 连接电脑。使用在线 AI 时，点 **Connect to Read19** 或 **Connect to Kifubara**，按[浏览器设置说明](INSTALL.md)操作。开局前选 **Manage connection → Test connection**。**After each move** 与较高 **Analysis depth** 可能更快消耗在线额度。连通后仍可能因账号额度或局面限制而无法分析。 [连接与手机配置](INSTALL.md#连不上时)
