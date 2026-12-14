# Developing IZIS Open

IZIS Open is an independent Go and study app for the UniWin M339 (Android 7.1, API 25). The optional Companion runs on Windows x64 and Linux x86-64. Start at the [developer guide](smart-go/README.md) and [test guide](docs/TESTING.md).

- `smart-go/app` owns the touchscreen, private games, cloud connections and physical I/O. Preserve application ID `cn.izis.local.smartgo.dev`, namespace `cn.izis.izisbridge`, signer, stored profiles and SGF compatibility.
- `smart-go/desktop` contains the installer and Python Companion. KaTrain and KataGo handle local matches. Discovery is untrusted. Keep certificate pinning, two-screen approval, authenticated controls, Android Keystore and private desktop profiles.
- Read [hardware notes](hardware/README.md) and [wire limits](hardware/protocol-reference.md#current-app-limits) before hardware changes. Retain the stock launcher service, command allowlist, LED limits, timing, acknowledgements, stable full-grid checks and exit cleanup. Use [simulation](hardware/simulator/) first. Coordinate actual board use with its operator. Verify handoff separately and label simulated results accurately.

## Work and verification

Investigate callers, tests and data risks first. Prefer simple, focused changes using existing libraries and conventions. Avoid speculative refactors, new frameworks and unrequested features. Protect user data and safeguards. Check actual user workflows and report results briefly.

From `smart-go/` with JDK 25 and SDK 37 run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. Run `python3 check_translations.py` and maintain English and Simplified Chinese [together](docs/LOCALIZATION.md). From a prepared `smart-go/desktop/` environment run `python -m pytest -q tests`. See the test guide for opt-in fixtures, device tests and release checks.

Keep the [player guides](docs/README.md) bilingual and separate from implementation notes. Keep generated output, old reports, manufacturer binaries, keys, provider links, pairing data and personal records out of Git and logs.

For an authorized candidate, verify the signed APK and update the exact pin in `desktop/board.py`. From `smart-go/` run `python3 package_installer.py` with that APK under `artifacts/v<version>/`. Follow the [release checklist](docs/RELEASE.md), inspect the allowlist and test the distributed files. Never publish stable releases or announce them without explicit authorization.
