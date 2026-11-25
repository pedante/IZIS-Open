# Smart Go 0.6.0 physical acceptance

Use the current 0.5 installation and its original signing identity. This checklist requires the actual IZIS board and a user report before physical acceptance.

## 1. Update in place

1. In Smart Go 0.5, take note of an existing save, pairing profile, theme, and brightness. Save any active match. Use **Back → Exit**, then wait for the board to go dark before proceeding.
2. Verify that the installed package and 0.6 APK use the same signing certificate. If they differ, stop the upgrade and obtain an APK signed by the original key.
3. From the repository root, substitute the board's authorized ADB serial and install in place.

   ```sh
   SERIAL='YOUR_BOARD_ADB_SERIAL'
   adb -s "$SERIAL" install --no-streaming -r smart-go/app/build/outputs/apk/debug/app-debug.apk
   adb -s "$SERIAL" shell am start -n cn.izis.local.smartgo.dev/cn.izis.izisbridge.MainActivity
   ```

4. Confirm the previously noted save is in **Library → My Games**. Resume the match and verify its history, rules, pairing, theme, and brightness. Clear the grid after leaving the match. Run the existing supplier handoff and match checks whenever the deployment also changes the desktop package. [Smart Go 0.5 checklist](PHYSICAL-ACCEPTANCE-0.5.md)

## 2. One professional SGF

1. In **Library → Sources → Download a GoGoD / ELF game**, enter `1846-09-11a`. This is the ear-reddening game between Yasuda Shusaku and Inoue Genan Inseki. To test Android file import, download the same record from the publisher, put it in Android Downloads, and use **Import historical SGF**. Both paths should converge on the same Library record. [Publisher’s download](https://smartgo.com/gogod/?sgf=1846-09-11a)
2. Search for **Shusaku**, the event, and **Ear-reddening Game** from the game comment. Favorite the game, rename its display title, and confirm that its original players, event and date remain in **Game details**. Verify **Comments** and **Complete AI** indicators.
3. Open Review and read the game comment. Select **Browse**, move forward and back, slide to move 15, and inspect the variation tree. Toggle **Show AI review**. Confirm ELF OpenGo and the recorded candidate variations are visible with no engine connected.
4. Slide to move 0, select **Guided**, and use **Review menu → Board synchronization → Synchronize physical board** with the empty grid. Wait for **Board synchronized**. Place Black at the green LED and wait for move 1. Switch to **Guess** and confirm the position stays at move 1 and the next-move LED is hidden. Tap **Hint**, confirm the LED is white, and place the indicated White stone.
5. Place a legal alternative from the next position, verify an existing branch is followed when present, then play a legal move outside the listed continuations. Add a personal note on the resulting temporary variation. Navigate out of it and choose **Discard**. Repeat and choose **Save**. Confirm the saved variation and note in **Branches** after restarting the app. Export to SGF and inspect the exported original line, branches, source comments, personal note, and ELF data.
6. In **Browse**, slide to move 40. White at R1 captured Black at R2. Switch to **Guided** and synchronize to move 40. Go back to move 39, remove White at R1, and restore Black at R2. Test the opposite order during redo and briefly place a wrong stone. The move number must stay fixed during every correction. Confirm the next move is accepted only after the target is synchronized. Repeat with **Review menu → Board synchronization → Occupancy-only sensors** and verify the manual color confirmation is required.
7. Choose **Review menu → Run analysis → Analyze this position → Local KataGo**. Confirm win probability, estimated lead, a candidate variation, policy and territory when present. Select a candidate and verify the LED only appears on an empty point of a synchronized physical board. Start **Review the main line**, verify progress and cancellation, rerun to completion and save the result. Reopen the SGF and inspect a few saved evaluations.
8. At move 30 choose **Review menu → Play vs AI from here**, select the side opposite the player to move, and choose **Local KataGo → Full strength**. Check that the engine's reply appears below the board while the board stays in place. Synchronize the actual stones, play another move, and use **End game** to save the continuation. Repeat with **Human SL rank** if available. Confirm discarding the second variation leaves the original and the saved continuation intact.

## 3. One live Josekipedia position

1. Open **Study → Explore Josekipedia**. Select the star point at **Q16** and the continuation at **S14** from the variation tree or **Review menu → Continuations**. These are SGF coordinates `pd` then `rf` and lead to public node **69108**. [Live node](https://www.josekipedia.com/db/node.php?id=69108)
2. Read the explanation and its classification. Follow each of the six continuations down to a leaf. Use the slider or select the fork in the variation tree to return between branches. The verified subtree has 27 positions, including its root. Compare fork choices and explanation text with the source if its editors have since updated the tree.
3. At the fork, use **Guess** and place a listed move without asking for a hint first. Switch to **Guided** during the same line. Verify that the mode switch keeps your move number and branch. Undo physically, follow a different branch, and check the LED corrections and synchronization status.
4. Add a personal note, favorite the position, request position analysis, and return to **Study**. Verify the favorite reopens that node with its original explanation and your personal note. Reopen it after disconnecting the network to confirm accessed positions are available locally.

## 4. Provider and hardware handoff

1. For configured Read19 or Kifubara accounts, explicitly request position analysis from each. Report which engine returned which fields. Use a shareable SGF if you choose to test **Kifubara hosted SGF review**. Confirm that it opens the hosted review in the browser.
2. While reviewing a game, go back to the Home screen and choose **Exit**. Check that all LEDs and board frame lights go dark. Open the manufacturer's app only after the session releases. Verify the manufacturer app can read the grid and use its LEDs.
3. Report the APK version, board model, pass/fail for each section, engine providers tested, and the first incorrect move number or correction action if a check fails.
