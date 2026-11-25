# Smart Go 0.7 physical acceptance

Record the installed package, signer fingerprint, APK SHA-256, board/firmware, Android API, panel density, companion revision and available engine models. Use a disposable match and copies of a pre-upgrade note, favorite, analysis and configuration. Keep the original signing identity when installing over 0.6.

| Workflow | Required observation |
|---|---|
| Upgrade and retained settings | Upgrade in place. Verify launch, dark/light setting, LED brightness, companion pairing and an existing Favorite. Reopen the move note and named variation at their saved positions. |
| Resume, branch and export | Continue a game with a review note. Finish two more moves, undo one, and play a different move. Review the updated path and the preserved annotated branch. Export, reimport and compare independently. |
| SGF position and board labels | Open the asymmetric annotated fixture; check triangle, square, arrow and text label coordinates. Toggle overlay analysis and both themes. An occupied recorded move should replay, while the same move entered in live play is rejected. |
| Guided and Guess | With a 9×9, 13×13 and 19×19 match, run Guided, Guess, Hint, Previous and Resume. Restore a capture in both possible orders. Verify exact board, current node and side to move at each completed sync. Repeat for a pass and occupancy-only confirmation. |
| Recorded and fresh analysis | On equal-depth siblings name each position and compare its evaluation/provider independently. A prior depth-only evaluation must remain hidden. Start a new request, navigate, cancel and retry, then switch provider. Verify displayed values and LEDs still refer to the requested position. |
| Network recovery | Disconnect the companion while a move is pending. Restore it and verify one move and one completion. Open a cached joseki offline and compare the preserved note and branch. Start the companion offline with the standard model available and the optional ranked model absent. Complete one move. |
| Export and storage failure | Export a 1.5 MB annotated game, including recreating the activity in the picker. Cancel one attempt, then export successfully; independently compare branches and comments. Use a disposable volume to check insufficient space and interrupted writes. |
| LED/serial handoff | Run normal, dim and bright settings. Verify empty-board guidance, capture correction and targeted lamp-off response. Exit and confirm lamps are dark and the manufacturer app owns the board. Repeat with reconnect after a failed cleanup acknowledgement. |

Record expected and observed results by step. Keep emulator and simulator evidence labeled separately. The original [version 1 physical procedure](../v1-readiness/PHYSICAL_DEVICE_ACCEPTANCE.md) supplies the broader board regression sequence.
