# IZIS Open Go on your IZIS

[简体中文](../docs/zh-CN/PLAYER.md) · [Installation and updates](desktop/QUICKSTART.md) · [Test record](V0.9_STATUS.md) · [Advanced setup and sources](README.md)

IZIS Open Go runs alongside the original apps on the UniWin M339. Use one board app at a time. An empty board and a short 9×9 game are the easiest way to check a new setup.

## First game

1. [Install the companion and APK](desktop/QUICKSTART.md). Start the companion on your computer. Leave the terminal open.
2. On IZIS, exit the stock game, clear the stones and open IZIS Open Go. Tap **New Game**, **9×9**, **Local Computer**, then **KaTrain**. Choose an approximate rank such as 7k. Select **Black** and **Start game**.
3. Choose your computer if prompted. Copy the fingerprint and pairing key from the private desktop terminal. The engine can take a moment to start. Keep KaTrain open.
4. Wait for synchronization. Place one black stone inside the centered grid. Wait for the reply, then place the indicated white stone. Follow any instructions to remove prisoners. For a wrong placement, lift the stone and let the board synchronize before trying again.
5. Use **Pass** to pass. After both sides pass, use **Score game**, mark dead groups, review territory and komi, and confirm the result. A score estimate during review does not change the recorded result.

<img src="screens/dark-setup.png" width="270" alt="Local game setup"> <img src="screens/light-options.png" width="270" alt="Handicap, rules and komi">

### Choose an opponent

**KataGo** offers full search or reduced search. **KaTrain → Playing style** exposes these choices through the updated local companion.

| Choice | What to expect |
| --- | --- |
| Standard | Approximate calibrated ranks 15k through 3d. Outside these ranks the app shows a Human SL profile. Use the extra rank menu for custom ranks or unranked strength. |
| Human-like | A rank profile from 20k to 9d using the optional Human SL network. |
| Historical Pro | Choose a professional era using Human SL. No individual player or fixed strength is implied. |
| Simple | Prefers simpler, more settled positions. |
| Territory or Influence | Favors secure points or outside development respectively. |
| KataJigo | Tries to win by half a point. |

A style describes the opponent's choices. **AI playing speed** changes the next opponent search. **Analysis depth** controls the visits used for study. See [optional model installation](desktop/QUICKSTART.md) for missing Human SL profiles.

<img src="screens/light-styles.png" width="270" alt="Playing style menu"> <img src="screens/dark-settings.png" width="270" alt="Display and board settings">

### Teaching and handicap

In **New Game → KaTrain**, turn on **Teaching**. Interactive lets you retry a flagged move or keep it. Feedback only lets play continue after a warning. A larger point threshold means fewer interruptions. Review afterward leaves play uninterrupted and uses available evaluations later. Request a full analysis separately if the report is incomplete.

For a local handicap game, open **Game options → Handicap**. Choose two to nine black stones. Check the rules and komi, which defaults to 0.5 for handicap games. Begin with a clear board and follow the setup lights. White moves first after setup. Initial stones do not count as played moves.

## Pause, restore or exit

Use **Game menu → Save and leave**. **Continue Game** opens the most recent available match. **Unfinished Games** lets you choose another. Reconnect to the same desktop profile or cloud provider. Follow the corrections until the screen shows the expected board. Check whose turn it is before adding a stone. Imported games with no result belong in Review.

Use **Back → Exit** from Home. Wait for the lights to go out and IZIS Open Go to release the board before opening a manufacturer game. If lights stay on, pause the handoff and check the connection. Keep the manufacturer launcher installed.

## Browse the Library

Tap the layout name in the upper right. IZIS Open Go remembers the choice across restarts. Switching views keeps the collection, search, filters, sort order and page.

| Compact list | Thumbnails (default) | Grid |
| --- | --- | --- |
| <img src="screens/library/dark-compact.png" width="240" alt="Compact historical results without boards"> | <img src="screens/library/dark-list.png" width="240" alt="Small final boards next to the game records"> | <img src="screens/library/dark-grid.png" width="240" alt="Two columns of large boards with player names below"> |
| <img src="screens/library/light-compact.png" width="240" alt="Compact list in light mode"> | <img src="screens/library/light-list.png" width="240" alt="Thumbnail list in light mode"> | <img src="screens/library/light-grid.png" width="240" alt="Grid in light mode"> |

On the 480 × 854 display, the same search shows six full records in **Compact list**, four in **Thumbnails** and two larger positions in **Grid**. The grid also fits [two columns on a phone](screens/library/phone.png) and [four on an 800 dp tablet](screens/library/tablet.png).

Tap a game or its board for details. Use **Continue game** to resume play or the star to change a favorite. For grouped records, the preview belongs to the first listed version. Tap the group to choose a source.

The board shows the end of the recorded main line or the saved position of an unfinished game. Moving through Review leaves that preview unchanged. Online entries without a local SGF show a plain square. Browsing never downloads a game or asks an engine for analysis.

## Review a professional game

Open **Historical → Sources**. Choose a collection or import a permitted SGF archive. Large imports can take time. Filter or search for a game, select a source version if prompted, then open **Review game**. Browse on screen or select **Board synchronization** in the Review menu. Guided shows what to play. Guess hides the continuation until a hint or attempt. Use **Notes** for your own comments. Save a variation explicitly before leaving. Game details also offer SGF export.

<img src="audit/v0.9.0/screens/03-josekipedia-guided.png" width="260" alt="Guided study in 0.9.0">

*Guided study in 0.9.0. In 0.9.2 a star identifies a recommended continuation.*

### Analyze and practice

- Select a position, then **Analyze** or **Review menu → Run analysis**. Choose a position or the main line and pick a provider. Full games can take time and may consume provider credits. Use **Cancel analysis** if needed. Save generated analysis from the Review menu.
- Choose **Regional analysis**, tap opposite corners, then **Analyze region**. The rectangle limits suggestions while the full game remains in context. Tap another pair of corners to change it. **Clear and return** restores ordinary review.
- Select **Game performance** after a game or in the Review menu. Check the coverage and provider before comparing colors. Partial reports use comparable evaluated moves only. Top five counts ranked moves. KaTrain approval includes the first choice and alternatives in the top five losing under half a point. Select a mistake to go back one move. Filter by side, use the arrows, or choose **Practice**.
- Under **Show AI review**, tap a candidate and choose **Sequence** when available. Step through, animate, pause or change speed. **Play on board** guides placement. Remove captures and synchronize before continuing. Use **Next** for a pass. A suggested sequence is one possible line. **Return** discards the preview. Continue independently or save it as a personal variation.
- **Play vs AI from here** starts a practice branch. Return to Review to keep working on the draft. Discard AI play to return to the original position.

## Study joseki

Open **Josekipedia** from Home. Choose a saved position or start empty. In Guided, **Continuations** lists choices in source order, including Pass. Green means Ideal, blue Good, red Bad, amber Trick and white Question. The star emphasizes the first eligible Ideal, or the first Good if none is Ideal. Use **Board lights** to cycle through more than twelve points. Pass has no light.

Tap a preview to read available commentary before choosing a move. A linked point highlights temporarily without playing. Look for explicit settled-position labels. Guess hides answers until you ask for a hint. Previously loaded positions can be explored offline. New positions and translations need internet access.

## Display, connection and privacy

- **Settings → Light / Dark** changes the theme. **LED brightness** offers Night, Normal and Daylight. Brightness and color visibility still need owner confirmation.
- If the computer disappears, wake it, run the companion and use **Retry connection**. Use **Search for computers** after network changes. Verify the fingerprint directly before accepting any new identity. A failed move submission may have reached the desktop. Check the restored position before repeating it.
- **Connections → Configure connections → Configure via phone** offers temporary HTTPS setup. Verify the fingerprint before entering any credentials. Read19 and experimental Kifubara need provider accounts. Cloud analysis sends game positions to that provider. Hosted review uploads the SGF and comments after confirmation.
- See [backup, update and removal](desktop/QUICKSTART.md#update-backup-and-removal) before replacing devices or reinstalling. Keep your paired desktop profile private.
