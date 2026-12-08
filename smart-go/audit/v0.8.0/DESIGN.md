# Smart Go 0.8 on the IZIS board

The board is the playing surface. The screen answers three questions during a game or review. Whose turn is it? What position am I looking at? What can I do next?

## Navigation

| Start | Destination | What happens next |
|---|---|---|
| Home → Play | New Game or Continue Game | Select an opponent or reopen the most recent unfinished match. Start game stays at the bottom of setup. |
| New Game → Game options | Rules, komi and analysis depth | The collapsed control shows the selected rules and komi. KaTrain reveals rank and teaching controls when applicable. |
| Match | Analysis or game menu | Undo, Pass and Resign stay at the foot of the screen. Score game appears after two passes. The game menu also offers other destinations. |
| Home → Library | My Games, Historical or Favorites | Each opens its collection directly. All Games, search, filters and source management share the same Library. |
| Game details | Review game or Resume review | Review appears before long metadata. An unfinished board record also offers Continue match. |
| Review | Browse, Guided or Guess | The lower controls remain visible while scrolling commentary, AI, move slider and variations. Tap the routing summary to change board input. |
| Review → Notes | Original text and personal note | Saving writes the personal note to its node. Temporary continuations still require an explicit Save or Discard when leaving. |
| Review → Analyze or menu | Position analysis, main-line review or hosted review | Open an engine’s setup form in place. The same menu offers play against AI from the current node and export. |
| Home → Study | Josekipedia | Resume the saved position, explore from the empty board or open a favorite. The same Review navigation follows live and cached branches. |
| Home → Connections | Status, configuration and diagnostics | Configure on the device or through the existing phone pairing flow. |
| Home → Settings | Appearance, move entry, analysis and LED brightness | Recovery controls appear when their associated condition applies. |

## Reading and playing

**One board layout.** A stable, full-width board keeps SGF marks, physical corrections, move targets and AI overlays in the same place. Switching layouts automatically when sensors synchronize would shift targets while a player is reaching for the screen. Scrolling the board away exposes commentary and analysis while the bottom navigation stays in place. The routing summary distinguishes a deliberate touchscreen choice, unavailable hardware, synchronization in progress and a synchronized board.

**Review context.** The header uses the game title. The bottom summary identifies the move, next player, line and draft state. Guided and Guess are adjacent. Notes and recorded AI remain separate actions. The move slider, continuation chooser and two-dimensional tree provide progressively more detailed navigation. Personal notes have their own editor preceding selectable source commentary.

**Collections.** The default Library reads one page of 40 groups. Search runs off the UI thread after a short typing delay. Local and online copies retain their source identity. The version chooser includes title, origin, content and favorite state. A new search can recover from an empty result in one action. Rarely used source maintenance stays inside the collection. Archive progress describes files checked, with free storage and the observed CWI working-space requirement on the source screen.

**AI.** Review distinguishes estimates at every move from estimates at some moves. Available layers depend on the result payload. The ownership legend identifies the estimated owner of empty intersections. The win-rate history uses a fixed probability scale. Existing position keys, recorded ELF moves, on-demand requests and cancellation govern which data can appear.

## Native design system

| Element | Use |
|---|---|
| Canvas and type | Warm ivory by day and deep green-black at night. Serif headings mark destinations. Android sans-serif carries control labels, text and values. |
| Primary and selected actions | A filled jade button commits the primary action. Selected choices have a tinted fill, outline and native selected state. |
| Status | Jade identifies current context. Amber carries board instructions. Destructive controls carry both explicit verbs and a red treatment. |
| Layout | Aligned screen margins, 8 dp panel corners, 6 dp horizontal control gaps. Navigation lives outside the review scroll container. |
| Targets | At least 48 dp for board actions, note previews, tree nodes and header controls. A focused interactive board opens a coordinate entry dialog. A1 is bottom left and column I is skipped. |
| Board graphics | Stone shading, last-move markers, SGF symbols, direction arrows and candidate ranks share the original board coordinate transform. The desktop uses its existing KaTrain palette. |
