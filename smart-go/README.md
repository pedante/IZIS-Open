# IZIS Open Go developer guide

IZIS Open Go runs on the IZIS touchscreen. For **Local Computer** games it sends board observations over paired TLS to the desktop companion. The companion keeps game history and runs a local KataGo process. Read19 and Kifubara can connect directly for KataGo games and study. The Android app talks to the installed IZIS launcher for sensors, buttons and LEDs.

[Redesign and navigation](audit/v0.8.0/DESIGN.md) · [Visual comparisons](audit/v0.8.0/VISUAL_COMPARISONS.md) · [0.9 findings, installation and acceptance](audit/v0.9.0/RELEASE.md)

[简体中文开发指南](../docs/zh-CN/DEVELOP.md) · [Player’s manual](MANUAL.md) · [Installation](desktop/QUICKSTART.md) · [Acceptance status](V0.9_STATUS.md)

## Architecture

- MainActivity and StudyUi render standard Android views. TrainingService owns foreground board access, request lifetimes and provider connections. BoardHardware, PhysicalPosition and LedController handle observation, correction and acknowledged light batches. See the [hardware guide](../hardware/README.md).
- GoGame stores cloud matches. GameStore uses private atomic files. StudyGame, StudyLibrary and HistoricalIndex handle SGF trees, personal overlays, cursors and the archive index. StudyReview validates temporary sequences. Performance uses comparable position evaluations.
- The desktop launcher starts a paired TLS listener. UDP is a discovery hint only. The client must match the pinned certificate and authenticate before engine startup. DesktopSession routes commands through KaTrain’s queue and checks lease, revision and request identity. TouchPlay schedules engine searches. Isolated study requests leave the active match alone.
- Keep Android credentials encrypted by Android Keystore. Do not log provider tokens, pairing keys, private game data or local profiles. Preserve FLAG_SECURE in production.

## Build and install Android

Use JDK 25, Android SDK Platform 37, Build Tools 36.0.0 and platform-tools. Set `JAVA_HOME` and `ANDROID_HOME` to your installations. From `smart-go/`:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb devices -l
SERIAL='YOUR_BOARD_ADB_SERIAL'
adb -s "$SERIAL" install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$SERIAL" shell am start -n cn.izis.local.smartgo.dev/cn.izis.izisbridge.MainActivity
```

The APK supports API 25 and uses application ID `cn.izis.local.smartgo.dev`. The stock launcher must be enabled. Use the board's existing authorized ADB connection on a trusted LAN (if enabled on the board, `adb connect BOARD_IP:5555`) or sideload from USB storage and open **IZIS Open Go**. An in-place upgrade requires the original APK signing key. If signers differ, stop and preserve the installed app and its games, pairing and credentials. On an existing development workstation, use its original debug signing configuration.

The [targeted regression and fixture commands](audit/v0.7.1/VERIFICATION.md) cover international SGFs, the full public CWI archive, and the 0.7 analysis workflow.

## Run the desktop companion

[Install and start on Linux or Windows](desktop/QUICKSTART.md) with `./install.sh` and `./run.sh`. Optional login startup uses `./install.sh --autostart`. Select Local KataGo to search and pair in place.

In **New Game → Local Computer → KaTrain**, choose a preset or enter a rank from 20k through 9d. KaTrain uses its calibrated strategy from 15k through 3d. Other KaTrain ranks use Human SL. KataGo offers Standard and Reduced search. The standard network still handles analysis and teaching. [Human SL release](https://github.com/lightvector/KataGo/releases/tag/v1.15.0) · [Model license and notice](desktop/HUMAN-SL-LICENSE.txt)

Keep using your existing launch command and runtime to retain desktop pairing and saved games. If you use another compatible KataGo executable, pass `--katago /path/to/katago`. Keep the runtime, certificate, and provider credentials private.

## Connect and play

1. Save and exit any stock board game. Clear the grid. Keep the board and computer on the same trusted LAN and allow TCP 8767 to the desktop from the board. Discovery also uses UDP 8767 and is optional.
2. On IZIS, open **Connections → Configure connections**. Choose **Configure via phone** for the QR code and HTTPS address, or choose a provider under **Enter on IZIS**. For local pairing, use **Find local computer** to search for a companion on UDP 8767. Enter the certificate fingerprint and pairing key from its **Android pairing** window. Enter the address and port manually for other ports or networks that block discovery. After saving, choose **Test connection** on IZIS.
3. Choose **Home → New Game**. Select KataGo or KaTrain, then choose the provider, size, color, and strength. Play each indicated opponent stone and remove captured stones as directed. KaTrain teaching pauses an attempted move for correction or **Keep my move**.
4. To stop, save or finish the game and use **Back → Exit**. Wait for the board to go dark and the hardware session to release before opening a stock board app. Close the desktop window after the board has released its session.

If discovery fails, enter the computer's IP manually. For TLS failures check the host/port, fingerprint and pairing key against the same desktop runtime. For stale sensors, check the stock launcher service and close competing board apps. For unconfirmed lighting cleanup, pause the handoff and inspect the board. On a debug build read `adb -s "$SERIAL" exec-out run-as cn.izis.local.smartgo.dev cat files/lighting-diagnostics.txt`. The expected shutdown trace includes `RGC`, `ALC` and local unbind.

## Cloud configuration

- **Read19** — Create a `kg_live_` analysis key in the Read19 account console. Paste it in **Connections → Configure connections → Read19**. The app uses it as a bearer credential for analysis and usage. The account-generated KaTrain WSS URL is also accepted for analysis. URL-only setup has no usage check. The desktop pairing key authenticates to your computer over pinned TLS and comes from the **Android pairing** popup. The fingerprint identifies the computer’s certificate. [Read19 developer documentation](https://read19.com/en/developers)
- **Kifubara** — Paste the personal WSS URL from your Kifubara account in **Connections → Configure connections → Kifubara**. Direct cloud connections offer KataGo search strength settings. Use the local companion for ranked opponents and KaTrain teaching. [Kifubara documentation](https://kifubara.app/katrain)
- **Phone setup** — The QR carries only a temporary HTTPS URL. The setup page saves one provider per session and closes after success, cancellation, or five minutes. A browser may warn about the board’s self-signed certificate. Compare its SHA-256 fingerprint with the board before proceeding. If your browser cannot display it, use a computer browser that can, or configure manually on the board. Manual and browser setup both save through Android Keystore.
- **Analysis** — Fast, Balanced, and Deep request at most 64, 160, and 400 visits per position. The default is **On demand**. Higher visits and **After each move** can consume a cloud allowance much faster. Provider analysis units follow the provider’s accounting. AI turns and teaching may request analysis needed for play.

## Library and Study

[Compare the three Library layouts](MANUAL.md#browse-the-library). Use the toolbar to switch between the compact list, the default thumbnail list and a responsive grid. [Performance and verification](screens/library/README.md)

Open **Library** for **My Games**, or choose **All Games**, **Favorites**, or **Historical**. **Sources** has the Android file picker, the GoGoD/ELF single-game download, desktop refresh, and OGS linking. Choose **I played** when importing your own SGF, or use **Add to My Games** in the game details. OGS linking uses a numeric profile ID and fetches public history. Use **Load older OGS games** to page back. The board stores the index and last-read positions locally. It keeps the game itself after a favorite, rename, or edit. Fox uses SGF import. [OGS developer documentation](https://docs.online-go.com/) · [Official Fox guide](https://www.foxwq.com/soft/userguide.html?lang=en) · [GoGoD/ELF downloads](https://smartgo.com/gogod.html)

Game details open Review. Use the move slider to scrub the active line and the variation tree to switch branches. **Notes** in the toolbar opens the source comments and lets you edit a personal note for the current move. Choose **Browse** for touchscreen navigation and **Guess** to hide the recorded continuation until you ask for a hint. Use **Review menu → Board synchronization** to choose physical or touchscreen play. Guided LEDs are green for Black and white for White. With occupancy-only sensing, confirm colors when prompted. New variations appear in the tree and can be saved or discarded.

Open **Study → Explore Josekipedia** to navigate its public branches. The app clears the physical LEDs on entry and restores the 19×19 grid when the board reports a smaller sensor grid. In Guided mode, tap the board or **Continuations** to follow a move. The board and continuation list use Josekipedia’s response order and matching numbers. Colors and move labels identify Ideal, Good, Bad, Trick and Question moves. The physical LEDs use green for Ideal, blue for Good (★ marks the brighter first Ideal or fallback Good), red for Bad, amber for Trick, and white for Question. **Board lights** pages through the LEDs when more than twelve choices are available. Switch to Guess to hide continuations until you ask for a hint. Use **Previous** or **Return to start** to explore another branch. Recent positions, notes, variations and favorites stay on the board. [Josekipedia move categories](https://www.josekipedia.com/info/contributing.php)

**Show AI review** appears when the current position has an evaluation. Ranked candidate markers match the list below the grid. With physical synchronization, the best candidate lights green and the alternatives light blue. Use **Review menu → Run analysis** to analyze a position or main line, or to open a hosted Kifubara review. **Play vs AI from here** starts from the selected position after physical synchronization. **Return to Review** keeps the continuation as a draft. IZIS owns that draft, and the companion supplies analysis. Failed replies offer **Retry** and **Connection help** at the same position. **Game menu → Discard AI play** returns to the exact starting position. Review asks whether to save draft variations when you leave. **Score position** opens a provisional count with dead-group marking and territory visualization. Local matches and local AI continuations offer **AI playing speed** for the next search. KataGo offers Human SL ranks when the local companion has the human model. [Read19 WebSocket contract](https://read19.com/en/guides/katago-wss-protocol) · [Kifubara remote engine](https://kifubara.app/katrain) · [Kifubara hosted import](https://kifubara.app/docs/import)

The Android SGF tree retains all stored property values, including provider extensions, and exports UTF-8 SGF. Personal notes and locally recorded analysis use extension properties so original comments and metadata remain available. Review accepts square boards from 2×2 through 25×25. Physical review supports 9×9, 13×13 and 19×19. Engines can impose smaller size limits or reject an unsupported SGF ruleset. Review assumes Japanese rules for analysis when the record omits a ruleset. Setup edits begin a new engine history segment at the edited position.

### Historical sources

Open **Library → Historical → Sources**. CWI player and tournament browsing indexes the public listing you select. Online-only search covers indexed catalog details. For saved games it also searches source comments and personal annotations. **Filters** can narrow the results by player, tournament, date prefix, board size, availability, comments, or recorded AI. **Online** games download when opened. **Save offline**, a favorite, or a personal edit keeps an offline copy. Source versions with the same verified move sequence remain selectable with their own annotations. [CWI collections](https://homepages.cwi.nl/~aeb/go/games/games/index.html)

- **ELF OpenGo** downloads one annotated game by GoGoD ID. Review identifies the recorded ELF evaluations separately from new engine analysis. [SmartGo single-game download](https://smartgo.com/gogod.html)
- **Kifubara** shows a phone QR code for its external catalog. Import an individually downloaded SGF to keep it in the Library. Review supports configured Kifubara engine analysis and shows a phone QR code after a confirmed hosted review upload. [Kifubara catalog](https://kifubara.app/games) · [Documented import API](https://kifubara.app/docs/import)
- **External websites** for CWI, GoGoD, and provider accounts offer phone QR codes. Native collection browsing, direct SGF downloads, file imports, and provider connections work without a browser on IZIS.
- **Archive import** accepts CWI ZIP or `.tar.gz` files, including the original `games.tgz`, and user-provided GoGoD ZIP files. The limits are 200,000 entries, 512 MiB expanded per archive and 12 MiB per SGF. Import reports progress and supports cancellation. The Library stores imported records locally and reads their SGFs on demand. The app package contains no historical game collection. [CWI archive formats](https://homepages.cwi.nl/~aeb/go/games/games/index.html) · [GoGoD collection and rights](https://gogodonline.co.uk/)

## Test without hardware

Use the [browser simulator and TCP/WebSocket bridge](../hardware/README.md#simulator-and-bridge) to try wire commands. Android instrumentation uses a mock manufacturer service. The desktop uses a separate synthetic full-grid fixture to check the paired TLS path with local KaTrain/KataGo. From `smart-go/desktop/` after setup:

```sh
.venv/bin/python -m pip install pytest
.venv/bin/python -m pytest -q tests
# Optional Linux integration check with Xvfb and a configured KataGo executable
xvfb-run -a .venv/bin/python -u tests/service_virtual_proof.py
```

## Contributing

Branch from the release branch for candidate fixes. Keep changes and tests focused. Run the Android commands above with `:app:lintDebug :app:assembleDebugAndroidTest`. Run instrumentation only on a disposable emulator with the matching test APK. The optional `-e screens true` instrumentation argument renders fixture views in the emulator app's private files. Inspect them for privacy before sharing. Run desktop tests from the desktop directory. The Windows workflow checks a fresh VM and a path containing spaces and Unicode. Report actual hardware results separately using the [physical checklist](audit/v0.9.0/PHYSICAL-ACCEPTANCE.md).

Submit a pull request describing affected workflows, commands, results, remaining risks and UI images for both themes. Exclude builds, credentials, games, proprietary SDK files and downloaded models. Keep release APKs as signed release assets. Update board.py's exact file pin after signing a new version and verify the certificate against the previous release.

## Dependencies and notices

[Project license](../LICENSE) · [KaTrain and included assets](https://github.com/sanderland/katrain/blob/f4981cf905cece90085ce4e3967415d0c16d525f/LICENSE) · [KataGo and third-party notices](https://github.com/lightvector/KataGo) · [Human SL](desktop/HUMAN-SL-LICENSE.txt). Installers fetch upstream components separately. See [Python dependencies](desktop/requirements.txt) and [Android dependencies](app/build.gradle.kts), including AndroidX, Material, OkHttp and ZXing. Game records, book references and online services retain their owners’ terms.
