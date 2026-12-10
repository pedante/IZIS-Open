# Smart Go Library performance diagnosis

On the same 97,833-game CWI database, 0.8 reduced median time from the final text edit to the first result draw from **1.02 s to 0.39 s**. It still missed frame deadlines while scrolling after the results were ready. The original **13.36 s** was a host-side interaction and verification measurement. It included typing, a deliberate delay, keyboard dismissal and an accessibility hierarchy dump. No timestamps from the original run divide those costs, so the exact cause of that outlier cannot be recovered.

## Controlled comparison

The comparison uses local source commits `97cd0f9` (0.7.1) and `5b8e1d2` (0.8.0). Temporary builds added timing markers around the existing code paths. The current working tree and the release APKs were kept separate from these probes.

Both versions used one i7-1065G7 workstation and one 480 × 854, 160 dpi AVD with Android API 25 x86-64, two virtual cores, 1 GiB RAM and SwiftShader. Each install began with a copy of the same version-3 CWI database. 0.8 then applied its normal index migration. The seed contains 97,833 games, 93,848 identities, no missing annotation values, and 1,773 raw matches for the case-folded search term `kitani`. Seed SHA-256 `c1ad04a68d746444d695b42eb0c0176f2253e7f3c477857c1209c2c5a8b9d992`.

The test opened Historical, focused Search games, entered **Kitani**, waited 400 ms, dismissed the keyboard, and verified a matching row. After the query and keyboard sequence settled, it reset frame counters and performed four identical 230 ms swipes. It repeated the sequence three times per release, then twice per release in reverse version order with separate frame traces. The first run of the first batch overlapped build work. The swap in version order and ranges help show host-load sensitivity. These were process restarts with a warm host file cache. The probes add small timing and logging overhead. No physical-board frame rates are inferred from the AVD.

## Search timings

Values are milliseconds, five runs per version. Stage medians need not sum to the median total. SQLite cursor measurements include execution, counting and cursor-window work. Ordered merge includes cursor and row work, so those rows overlap. First draw measures submission of the first app draw, ahead of frame presentation. The host accessibility inspection can overlap application work.

| Measurement | 0.7.1 median (range) | 0.8.0 median (range) |
|---|---:|---:|
| Final text edit to background query start | 121 (120–121) | 120 (120–121) |
| Annotation backfill check | 383 (362–1,657) | 0.4 (0.4–1.1) |
| Ordered result scan and pagination merge | 384 (317–437) | 233 (211–525) |
| Cursor time inside the ordered scan and merge | 371 (311–432) | 231 (208–522) |
| Pagination merge residual after cursor, select and row decoding | 3.9 (2.4–8.7) | 1.2 (1.0–1.3) |
| Metadata decoding across cursor phases | 5.2 (3.6–6.5) | 3.2 (2.5–4.7) |
| Version lookups | 15 (14–19) | 7 (3–19) |
| Overlay hydration, final grouping and sorting | 11 (7–22) | 9 (6–10) |
| Entire worker query | 847 (722–2,070) | 247 (222–555) |
| Row view construction on the UI thread | 44 (39–76) | 21 (18–31) |
| Final text edit to first result draw | 1,022 (890–2,276) | 394 (369–714) |
| Host input-text command | 318 (269–409) | 283 (276–344) |
| Host Back command to dismiss keyboard | 279 (230–417) | 196 (194–312) |
| Host accessibility inspection | 1,459 (1,394–2,497) | 1,275 (1,261–1,368) |
| Host end-to-end verification, including 400 ms wait | 2,457 (2,392–3,723) | 2,208 (2,150–2,272) |

The keyboard was visible after focus in the four phase-trace runs. The host Back time includes ADB and input delivery. It is not a measurement of keyboard animation duration. Search and keyboard activity produced 13–17 app frames per captured segment, with slower UI-thread frames clustered in that interval. In the reverse-order trace the search interval had p95 of 57 ms in both 0.7.1 runs and 27–32 ms in 0.8. Keyboard rendering belongs to the separate IME process. The frame counts here are for Smart Go.

Page one decodes 83 projected rows in both releases and returns 41 group keys, including the lookahead group. In the single measured page-two transition per release, 0.7.1 drew at **731 ms**, with **566 ms** on the worker. 0.8 drew at **365 ms**, with **212 ms** on the worker. The current pagination replays the ordered prefix before discarding preceding keys. Page two does not establish a deep-page bound.

## Bottlenecks and proposed final corrections

1. **The main remaining search cost is SQLite scanning.** `instr(search, ?)` and `instr(annotations, ?)` evaluate substring predicates during the ordered scan. In 0.8 that cursor work accounted for a median 231 ms of a 247 ms worker query. In 0.7.1 the additional annotation backfill probe visited the primary-key index despite finding zero missing annotations. The sparse index in 0.8 removes nearly all of that cost. Keep the sparse index, bounded first cursor and existing SQLite storage. Test an exact, semantics-preserving candidate scan over narrower searchable data before considering a schema change. Preserve substring, annotations, source-version grouping and offline behavior. A mixed-order `date DESC, id ASC` index removed a temporary sort on host SQLite but did not materially improve the Kitani query. The host measured roughly 0.34–0.36 s in either configuration, so the index alone is not justified for this search.
2. **The reported 13.36 s is not reproducible under the controlled sequence.** The 0.8 first draw took 0.37–0.71 s. The inspection itself took 1.26–1.37 s on these runs. The old run used repeated UI hierarchy inspection during concurrent testing and reported verification time with no draw marker. The available record supports a mixed automation and application result, not a 13.36-second SQL or UI stall. Replace hierarchy polling with a first-result draw timestamp for the app metric, and keep the automation time separate.
3. **Scrolling jank persists independently of search.** Across five runs each, the app reported 32–76% late scroll frames in 0.7.1 and 20–84% in 0.8. The reverse-order frame traces showed p95 of 17–18 ms and 33–68 slow draw-command frames in 0.8, with 0–1 slow UI-thread frames. The late scroll samples spent a median 4.9–7.3 ms from issuing draw commands to swap and 8.5–11.4 ms from swap to completion. The visible jank is in HWUI draw and presentation on this emulator. The substantial overlap across releases and the software GPU prevent attribution to a specific row drawable or a release-wide regression. Profile the same completed-result scroll with GPU acceleration on the real device before changing row rendering. If reproduced there, A/B-test row drawable and text complexity in isolation.
4. **Cold first access and queued work are separate from steady-state search.** Upgrading the seed opened the 0.8 database and created its indexes inside the first select, measured at 1.48–2.04 s. Warm 0.8 browse drew in roughly 0.18–0.21 s. In 0.7.1 the first My Games query held the single worker and delayed the subsequent Historical request by up to 6.13 s in the concurrent run. The existing debounce cancels pending tasks on its handler, and already-running stale queries can still delay a newer request. Consider a focused stale-query cancellation check before each expensive stage, with a regression case for slow typing and switching tabs during a query. Measure migration separately and surface its progress if it is visible on the real board.

No production Library, database, sensor or LED code was changed as part of this diagnosis.

[Stage timing samples](query-timings.txt) · [Interaction, frame and SQL evidence](interaction-timings.txt) · [Physical acceptance](PHYSICAL-ACCEPTANCE.md)
