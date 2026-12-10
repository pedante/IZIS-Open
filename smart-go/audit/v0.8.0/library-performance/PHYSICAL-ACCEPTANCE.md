# Focused IZIS acceptance

| Setup | Observed |
|---|---|
| Device | Uniwin M339, RK3399, 480 × 854, API 25. Firmware build identifier includes `NHG47K` and `eng.uniwin.20221203.171824`. |
| Deployment | ADB initially reported offline. The operator restored connectivity and completed the in-place update. The installed APK was pulled to the workstation and matched the signed Study and lights build byte-for-byte, SHA-256 `f0f637a844450264e38d526a8aad72a30c1be9f6f1efb10f924876affc1ddd1a`. Version 0.8.0, code 14. |
| Saved data | Existing game files and Library files were present after the upgrade. The Home screen still offered continuation of the 9×9 KaTrain game. The earlier White +2.5 match remained in companion history. No uninstall, data clear, or additional install was performed. A full before-and-after device data comparison was unavailable because the operator completed the upgrade while ADB was offline. |
| Test match | 9×9, local KaTrain 7k, operator playing White. The New Game screen displayed teaching enabled with a three-point threshold. |

## Physical results

Times below use the board's clock.

| Check | Result |
|---|---|
| Placement and persistence | The operator reported F4. The first White placement appears at 07:57:21.557 and decodes to **G4** in the active 9×9 crop. The desktop SGF stores the same coordinate as `W[gf]`. The move and the opponent reply were saved, and the screen returned to **Your turn. Place White.** The physical-coordinate discrepancy remains open pending a known-intersection test. |
| Placement timing and turn LEDs | The controller received Black's turn command at 07:57:29.175 and White's at 07:57:31.216, **7.62 s** and **9.66 s** after the first sensor report of the White placement. Both commands received `LOS` acknowledgments. These are command timings. They include desktop verification, teaching and reply work that was not timed individually. |
| Outside-frame placement | The full-grid sensor reported an out-of-grid stone at 07:59:12.078 and removal at 07:59:21.696. The operator confirmed seeing the warning. Continuous White illumination and the immediate post-removal screen were not confirmed. |
| Finish and frame cleanup | The test match saved Black by resignation. The turn-off command received `LOS` at 08:01:27.549. The matrix clear command received `ALC` at 08:01:30.891. The initial result confirms controller acknowledgment. Optical verification and score-confirmation of a two-pass ending are separate. |
| Existing Library review | A saved 9×9 game reopened on the board. The screen showed move 37, the move slider, variation tree, Guided and Guess. It reported an outside-grid stone at N3 and a synchronizing board. The operator subsequently matched the position and entered local KataGo play from Review. At move 38 the screen reported Board synchronized, Personal variation, Unsaved, and Local KataGo is choosing a move. The existing recorded line remained identifiable in Review. Save/Discard was not exercised during this session. |
| AI takeover recovery | Local KataGo did not complete the first reply. Review displayed raw `connect timed out` while retaining the same synchronized position and unsaved draft. The operator independently reported a connection timeout. The desktop listener was present on port 8767 when checked afterward. A board-originated TCP probe reached the TLS listener, and four LAN pings returned with 4.93–162.14 ms round trips. Those later checks confirm recovery of transport reachability, and the original timeout's origin remains unconfirmed. The operator retried from move 38. Smart Go advanced to move 39 and requested Black at F3. The operator reported that the desktop window was out of sync. Review uses the companion as an analysis provider for a separate Android-owned game tree. The desktop game window does not mirror it. The raw failure message and the lack of a clear ownership cue are usability defects. Offer retry and a connection check from the retained position, and identify which screen owns the variation. |
| Intermittent turn-light commands | Four `LED10` to `LED21` transitions occurred between 07:59:01 and 07:59:46, lasting about 4–6 s each, during the same match. The controller acknowledged the commands. These were app-issued changes, with no established firmware malfunction. The current Android fallback requests turn lights off during a connection interruption or unavailable board state. The trace did not record the exact reason for each fallback. |

The most useful follow-up for placement is a one-stone test at a documented touchscreen coordinate with the physical frame and orientation recorded. For the intermittent turn-light commands, add a state-transition reason to the existing diagnostics, then repeat the same match and correlate the fallback with companion connection and sensor freshness. Preserve the existing serial protocol and acknowledgment policy.

## Still open

The test covered the installed build, match placement, an outside-frame correction, controller acknowledgments at game end, Library Review, and retrying an AI continuation. Confirm the final optical state of both turn lamps and every frame light, the two-pass scoring path, Josekipedia Guided-to-Guess suggestion cleanup, and the coordinate discrepancy in a controlled position. The earlier acceptance checklist also covers capture ordering, 19×19 play, clock buttons, sustained use and device handoff.

[Library measurements and final correction priorities](DIAGNOSIS.md)
