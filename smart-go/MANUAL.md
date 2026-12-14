# Using IZIS Open Go

[简体中文](../docs/zh-CN/PLAYER.md) · [Installation and first game](desktop/QUICKSTART.md) · [Documentation index](../docs/README.md)

Choose **Settings → Language** for System default, English or 简体中文. In Chinese, use **设置 → 语言**. The [installation guide](desktop/QUICKSTART.md) shows both language selection and optional online accounts.

## Play against AI

Choose **New Game**, a board size and an **AI provider**. For a first game, try 9×9 with **Local Computer**. Exit any stock game and clear all the stones, including those outside the centered playing area. Start the companion before connecting. For **Read19** or **Kifubara · Experimental**, configure the provider first. These services need internet access and an account or compatible endpoint. The board still needs to see your stones.

Once the screen says it is your turn, place one stone. Let it settle. After the engine responds, put its stone at the indicated coordinate. For a capture, remove the prisoners. If you have moved an unrelated stone or used the wrong color, follow the text until the board matches again. Green means a Black placement or restoration and white means White in ordinary match guidance. A green border on 9×9 or 13×13 marks the playing area.

Use **Undo**, **Pass**, or **Resign** in Match. Undo changes the target position and you restore the actual stones. After two passes, match the board and choose **Score game**. Mark dead groups and, when needed, neutral points. Check the rules, komi, and count before confirming. The saved result is the agreed score or outcome. An AI's estimated lead doesn't decide it.

<img src="../docs/presentation/screens/dark-setup.png" width="250" alt="New game on the 1.0 candidate in dark mode"> <img src="screens/light-options.png" width="250" alt="Rules and komi in the earlier release candidate">

### Choose an opponent

**KataGo** with **Standard** gives the engine its normal search. **Reduced search** limits its budget. The cloud match providers expose KataGo strength rather than the KaTrain styles and teaching controls. **Local Computer → KaTrain → Playing style** offers these choices:

| Setting | How it plays |
| --- | --- |
| Standard | Use calibrated approximate ranks from 15k to 3d or choose an unranked strength. Outside that calibrated range, the ranked option needs Human SL. |
| Human-like | Choose a Human SL rank profile from 20k to 9d. |
| Historical Pro | Choose an era from the available Human SL profiles. |
| Simple | Prefers settled positions. |
| Territory / Influence | Favors secure territory or outside influence. |
| KataJigo | Tries to win by half a point. |

Install the optional Human SL network for Human-like or Historical Pro. In a supported local match, **Game menu → AI playing speed** changes subsequent opponent searches. **Analysis depth** is the separate budget for reviewing positions. In a local game, **Game options → Handicap** lets you set two to nine fixed Black stones. Start from an empty board, then place the stones the app indicates. White plays first and handicap komi starts at 0.5. [Optional model setup](desktop/QUICKSTART.md#optional-setup)

### Learn from mistakes

In a local KaTrain game, enable **Teaching**. Choose **Interactive** if you want to stop at a flagged move, reconsider it, or use **Keep my move**. **Feedback only** warns and continues. **Review afterward** keeps the game moving and makes available evaluations useful afterward. A larger **Mistake threshold** means fewer interruptions in modes that use it.

After a game or in Review, open **Game performance** when evaluations are available. Look at coverage before comparing the two sides. A report can be partial. A top-five move ranks among the engine's first five candidates. KaTrain's approved moves include the top choice and top-five alternatives that lose less than half a point. Jump to a mistake or use **Practice** to try again.

## Save, continue or leave

While playing, choose **Game menu → Save and leave**. **Continue Game** on Home opens the most recent available match. **Unfinished Games** lets you choose another. Reconnect to the same companion profile or cloud provider. Follow the corrections until the physical and saved positions agree and check the turn before playing. An imported SGF can be reviewed and varied. It is not automatically a resumable match.

To switch to a stock app, return to Home, press Back and choose **Exit**. Wait for lights to clear and the manufacturer launcher to return. If cleanup is unconfirmed or lights remain, check the board connection first. [Hardware handoff](../hardware/README.md#hand-the-board-back-to-the-original-app)

## Browse the Library

**My Games** contains your saved or added records. **Historical** opens historical sources. **Favorites** is for anything you have starred. Use **All Games**, search and filters when you are unsure where a record is. The current collection, query and page survive switching the display between **Compact list**, **Thumbnails** and **Grid**. A thumbnail shows the final main-line position or the saved position of a match. An online-only item shows a placeholder until the SGF is available locally.

<img src="screens/library/dark-list.png" width="235" alt="Dark thumbnail list with historical games"> <img src="screens/library/light-grid.png" width="235" alt="Light grid showing the same search">

Open **Sources** to import an SGF or a supported archive. Select **I played** for your own imported game, or **Add to My Games** later. You can search indexed metadata before download, and comments and personal notes for records held locally. When entries have multiple source versions, choose the one you want to review. Favorite, rename, or export from **Game details**. Removing a physical match from the library may affect the matching saved game, so export and back up first.

CWI collection listings, individual GoGoD/ELF downloads and public OGS history are available through their source flows. OGS uses a numeric profile ID. For Fox, bring an SGF. Kifubara's external catalog opens via a phone QR link. The app does not bundle a historical collection. The right to view a game and the right to redistribute an annotated archive are separate. [Source formats and limits](../docs/SOURCES.md)

## Replay a game or study joseki

Open a record's **Review game** and choose **Browse** to move freely on screen, **Guided** to follow a visible continuation, or **Guess** to hide it until you try or choose **Hint**. Use the slider or **Continuations** to change positions or branches. In the Review menu, **Board synchronization** lets you use the physical board or switch to **Touchscreen only**. In physical review, restore the selected position first. A regular guided Black move is green and a guided White move is white. **Confirm colors** can appear in the occupancy-only routing mode.

Open **Josekipedia** from Home. Choose **Explore Josekipedia**, or **Continue Josekipedia study** if you have a saved position. Read the source explanation, compare moves, then make a choice on the screen or the synchronized board. **Continuations** follows source order. The star emphasizes the first eligible Ideal, or a Good move when there is no Ideal. Here green is **Ideal**, blue **Good**, red **Bad**, amber **Trick**, and white **Question**. **Board lights** pages through options when available. Pass has no light. A linked coordinate can highlight a point without playing it. Previously loaded branches can be revisited offline. New positions and online translations need the internet.

<img src="audit/v0.9.0/screens/03-josekipedia-guided.png" width="240" alt="Historical screenshot of Guided Josekipedia, before the star marker was added">

## Analyze a position and explore a variation

In Review, use **Analyze** for **Analyze this position**, **Review the main line**, or **Regional analysis**. Choose a provider for position or line analysis. For a region, mark opposing corners and choose **Analyze region**. Regional analysis uses Local KataGo and restricts candidate locations while keeping the whole board in context. A full review can take time and use cloud quota. Use **Cancel analysis** when needed and **Save generated analysis** to keep results. A locally stored record, its variations and its recorded analysis can be opened offline.

**Show AI review** displays the evaluations available for that position. Candidates are searched moves. Policy is the engine's initial preference distribution. Ownership estimates which side controls a point. Win rate and estimated lead describe an engine's evaluation. A recorded result or agreed count has its own meaning.

Open a candidate and choose **Sequence** when the engine supplied a line. Step through it or animate it. **Play on board** lets you follow the sequence physically. Remove captured stones before continuing and use the screen control for a pass. Choose **Return** to leave that preview. To try your own continuation, play in Review and explicitly save the draft. **Play vs AI from here** starts a practice branch. You can return to Review with the draft or discard the AI continuation to return to the original position. Use **Notes** for personal comments.

## Use the buttons and lights

In a live match, the physical Black and White buttons select analysis views when the position and provider support them. Press the same shortcut again to hide that view. These are fixed shortcuts. Use the screen's **Pass** and **Undo** for those actions.

| Physical button | Match view | Typical LED guidance |
| --- | --- | --- |
| Hold White | Best | Up to four red candidate moves. |
| Tap White | Policy | Blue shades for likely plays. |
| Tap Black | Quality | Green, amber and red show searched move loss. |
| Hold Black | Ownership | Strongest displayed Black and White ownership points use green and white. |

The same colors have different meanings in Match, Review and Josekipedia. Read the label and coordinate when the light alone is unclear. **Settings → LED brightness** offers **Night**, **Normal**, and **Daylight**. Light and dark change the screen. **Submit stable human moves automatically** can be turned off. Then use **Game menu → Confirm move** or **Settings → Confirm physical move**. On a touchscreen board that accepts point selection, keyboard or accessibility click opens a coordinate picker. Enter a coordinate such as E5, skipping the letter I.

## Connect an online provider

In **Connections**, choose **Find my computer** for local play. For online AI, select **Connect to Read19** or **Connect to Kifubara** and follow the [browser setup instructions](desktop/QUICKSTART.md#online-ai-is-optional). Use **Manage connection → Test connection** before starting. **After each move** and higher **Analysis depth** can spend cloud credits faster. A provider can be reachable while a particular analysis is unavailable or out of quota. [Connection troubleshooting and privacy](desktop/QUICKSTART.md#troubleshooting)
