# Smart Go 0.9 physical acceptance

The operator confirmed the real IZIS was disconnected. ADB had no physical target. The test target used in this release was Android API 25 on an emulator. The manufacturer Binder fixture, simulator results, and controller acknowledgments cannot establish optical behavior, physical orientation, battery draw, or temperature. The existing IZIS installation was untouched during this session.

## Controlled real-board session

Use the signed candidate and installation command in [Release](RELEASE.md). Record the real serial, firmware, start time, theme, sensor mode, board size, engine/model, charge status, battery temperature and app memory. Sample the same indicators after a normal play session.

| Check | Operator action and expected evidence | 0.9 physical status |
|---|---|---|
| In-place upgrade | Record installed version and selected existing games, favorite, pairing and configuration before installing. Reopen them afterward. | Open |
| Routine coordinates and 9×9, 13×13, 19×19 | Orient the board with A1 at the lower left of the player-facing grid. Clear every stone. With the matching size active, place one stone at a time at A1, J5 (19×19), L5 (13×13), G3 (9×9), the applicable center E5/G7/K10, and the opposite corner J9/N13/T19. Lift each stone before the next test. Record board size, physical coordinate, raw sensor index, Android coordinate, desktop coordinate when paired, and SGF coordinate. For small grids use the centered active frame. | Open |
| Turn lamps and per-stage response | Start a local match with teaching enabled. Place a legal stone and keep it in place while the screen announces verification and thinking. Record timestamped `SmartGoTiming` and `lighting-diagnostics.txt` alongside the observed light transitions. Repeat on a deliberate companion reconnect and during an outside-frame correction. | Open |
| Two passes and scoring | Pass twice with the final stones in place. Select **Score game**, mark a dead group on-screen, verify totals and confirm. Observe both turn lamps and every frame/intersection lamp at completion. | Open |
| Josekipedia Guided → Guess | Synchronize a branching study position. Confirm the Guided suggestion lights optically, switch to Guess, look at the same intersections, then request a hint. Include a node with multiple LED pages and a red classified continuation. | Open |
| Physical capture Undo and Redo | Go to an ordinary Library position immediately before a capture. Play it, remove prisoners, use Previous, restore their original stones and then select the capture again. Test an incorrect occupied point and correct empty point during reconciliation. | Open |
| AI recovery and variations | From an imported game select **Play vs AI from here**. Interrupt the companion during a reply. Record the displayed error, reconnect and select **Retry**. Finish the temporary match, save the branch, reopen the record, and check the original line and the unrelated desktop game. | Open |
| Manufacturer handoff | Use the normal exit to the manufacturer application. Observe both turn lamps, every frame/intersection lamp and resumed sensing in the vendor application. Repeat following a reconnect. | Open |
| Sustained behavior | Scroll the completed results of the large Historical collection on the real device. Record app frame timing. Play a sustained session across the normal match and study workflow and record responsiveness, memory, temperature and battery readings. | Open |

The reported F4/G4 discrepancy is closed as an operator placement-identification mistake. Coordinate implementation was left at the 0.8 mapping.

For timing, the Android trace records sensor changes, dispatch and receipt of desktop verification, polled teaching events and consecutive committed moves. The lighting trace records requested turns with context, command dispatches and controller acknowledgments using Android elapsed time. Teaching and committed-move observations are bounded by the companion poll interval, and deliberate operator observation is required for the physical lamps.
