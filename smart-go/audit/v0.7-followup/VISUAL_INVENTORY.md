# Smart Go 0.7 visual inventory

These screens document the current product for the 0.8 design discussion. Android captures use the signed 0.7.0 APK on disposable API 25 emulators with a native **480 × 854 pixel** framebuffer at **160 dpi**. Both values were verified with Android display commands. The Android originals are full-resolution PNGs. The contact sheets use thumbnails for comparison. KaTrain is shown in its native Linux application window with its own desktop palette.

The capture set uses disposable games and settings, a public annotated ELF game, live Josekipedia source responses and a paired local desktop engine. Pairing forms were captured empty. I used the repository's serial mock in a separate disposable emulator package for native Match and sensor-correction screens. Board-unavailable screens come from the APK with no sensor service. Physical IZIS LEDs and live stone sensing require board acceptance.

## Contact sheets and interactions

| Area | Contact sheet | Primary on-screen interactions |
| --- | --- | --- |
| Home and New Game | [Home and New Game](inventory/contact-sheets/01-home-new-game.png) | Start a match or resume the latest unfinished one when present. New Game is a full-screen dialog. Select board size, provider, engine, strength or rank, stone color, rules, komi and analysis depth. |
| Match and Analysis | [Match and Analysis](inventory/contact-sheets/02-match-analysis.png) | Match shows the active players, board guidance and Undo, Pass, Resign and Score game. Its Analysis screen switches among the available board and graph layers. Review has its own analysis menus, engine chooser, candidate details and save action. Recorded ELF data and generated KataGo data use the same review board. |
| Library and Historical Sources | [Library and Historical Sources](inventory/contact-sheets/03-library-historical-sources.png) | Switch between My Games, Favorites and Historical. Enter a search or open filters, then select a row for details. Details can open review, favorite, rename, export or add an eligible record to My Games. Sources manages public OGS history and game imports. Historical Sources opens catalogs, archives and individual ELF/Kifubara records. |
| Review, Guided and Guess | [Review, Guided and Guess](inventory/contact-sheets/04-review-guided-guess.png) | Browse follows the record with touchscreen navigation. Guided exposes recorded continuations. Guess offers a hint before advancing, and the board accepts an alternative. Previous, Next, the slider and variation tree change the selected review node. The overflow opens board synchronization, analysis, comment navigation and export. |
| Variations and Annotations | [Variations and Annotations](inventory/contact-sheets/05-variations-annotations.png) | Select a continuation from the fork dialog or a node in the tree. Open Notes to read original text or edit a separate personal note. Play an alternative to create a temporary line. Leave review to trigger save, discard or keep editing. |
| Josekipedia Study | [Josekipedia Study](inventory/contact-sheets/06-josekipedia-study.png) | Start or resume from Study. Choose colored suggestions or play a move on the board. The available continuations and comments change with the selected node. The same review menu can favorite a position, show source details and refresh its continuations. |
| Settings and Connections | [Settings and Connections](inventory/contact-sheets/07-settings-connections.png) | Change Light or Dark, analysis behavior and depth, automatic move entry and LED brightness. Open Connections to inspect statuses and configure Local Computer, Read19 or Kifubara. |
| Dialogs, loading, empty and error states | [Dialogs and states](inventory/contact-sheets/08-dialogs-loading-empty-errors.png) | Compare provider selection, import and form prompts, physical help, empty search/favorites, analysis progress, missing configuration or board feedback, and save/discard confirmation. |
| Desktop companion | [Desktop companion](inventory/contact-sheets/09-desktop-companion.png) | In KaTrain, switch between Play and Analysis, navigate the tree and change overlay selections. Its menu opens new game, save/load, analysis and engine settings. The IZIS connection status is in the playback footer. Pairing is configured from the companion and Android Connections. |

## Existing navigation map

```text
Home
├─ New Game dialog ──→ Match ──→ Analysis / Result
├─ Continue Game ────→ Match
├─ Library
│  ├─ My Games / Favorites / Historical ──→ Game details ──→ Review
│  ├─ Sources ──→ OGS, Fox and SGF import or refresh
│  └─ Historical Sources ──→ CWI, ELF, Kifubara, GoGoD and other SGFs
├─ Study ──→ Josekipedia ──→ Review
├─ Settings ──→ Appearance, move entry, analysis depth and LED brightness
├─ Connections ──→ Connection details / Configure connections
└─ System Back ──→ Exit and release the board / Stay

Review
├─ Browse / Guided / Guess
├─ Notes / Move slider / Variation tree
└─ Overflow ──→ Board synchronization / Continuations / comment navigation
               / Run analysis / Play vs AI from here / Export SGF
               / Josekipedia favorite position, details and refresh
```

The match menu provides shortcuts to the main destinations. Back from live Analysis or Result returns to Match. Back from a game review returns to Game details. Back from Josekipedia review returns to Study. An unsaved variation or AI continuation can introduce a confirmation before leaving.

## Full-resolution originals

[Open the screenshot index](inventory/SCREENSHOTS.md) for individual PNGs, organized by category and theme. Desktop uses KaTrain's single observed palette. Physical LED output, sensor corrections against actual stones and authenticated Read19/Kifubara result screens require their respective hardware or live sessions.
