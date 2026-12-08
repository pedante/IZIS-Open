# In-place installation and physical acceptance

Use the existing board installation and its authorized USB or trusted LAN connection. Record its firmware, sensor type, density, theme, companion version and battery level. Export an important personal game before testing. From the smart-go directory, substitute the board serial shown by adb.

```sh
adb devices -l
SERIAL='YOUR_BOARD_SERIAL'
adb -s "$SERIAL" install --no-streaming -r artifacts/v0.8.0/Smart-Go-0.8.0.apk
adb -s "$SERIAL" shell am start -n cn.izis.local.smartgo.dev/cn.izis.izisbridge.MainActivity
```

A signature mismatch requires the signing identity of the installed app. Preserve the installation and its data. Record the APK digest from the validation report.

1. Reopen an existing favorite, long international comment, personal note, branch, in-progress game and saved pairing. Confirm the same position, current player and LED brightness.
2. Start a 9×9 match and a 19×19 match. Confirm both players and expected placements. During a capture, replace one wrong-color stone and clear prisoners in both orders. Add a stone outside the smaller grid and verify the correction before another move is accepted.
3. Open an annotated game in Guided. Match the physical position. Compare active mode, line, next player and lights. Use physical Undo and Redo across a capture and a pass. Try switching Browse → Guess → Guided. Tap the input summary to reconnect the physical board after choosing touchscreen-only.
4. Explore a fork on the touchscreen and with stones. Discard one draft, save another, restart and inspect both branches. Read an original comment and edit a personal note with the keyboard open. In a long record, scroll the analysis and tree while the footer remains usable.
5. On a Josekipedia node with many choices, page LEDs only after the board is ready. Test Guess and Hint, change branches and return. Disconnect, reopen a cached position and retry an uncached request after reconnecting.
6. Request AI on one branch, switch to another and compare the engine, recommendations, ownership and turn. Cancel a full-game review, save partial analysis, reopen it and confirm its coverage. Play against AI from the selected position, finish and resolve the variation.
7. Test both palettes in room light and bright light. Activate a corner and center with a keyboard or screen reader. Test increased system font size, long game names and coordinate errors. Record glare, clipping, missed targets or ambiguous LEDs.
8. Exit to the manufacturer’s app. Verify all frame and intersection lights clear and that sensing returns to the manufacturer’s app. Repeat after a reconnect. Record measured response time and temperature over a normal playing session.

The existing [capture and correction checklist](../v1-readiness/PHYSICAL_DEVICE_ACCEPTANCE.md) identifies specific historical positions for reproducible hardware checks.
