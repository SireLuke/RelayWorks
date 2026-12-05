# Dual² Council for Android

Install the supplied Dual2-Council-Android-v0.2.apk on Android 9 or later. The active WebView provider must support MULTI_PROFILE. If the app displays its compatibility screen, update Android System WebView or Chrome and reopen it. This is a debug-signed, sideloadable preview. It uses its own package, dev.dual2.council, and can coexist with Dot’s preview. Its browser profiles and saved URLs are local to this app.

## Using the deck

Tap a seat to select it for the address bar. Blades displays the selected seat at phone size. Quad displays all four live pages. Council arranges four upright seats around the center pie. Use a corner node to fold or reopen one seat, or use the center button to fold and reopen them together. The WebViews stay allocated across these layout changes. Android may reclaim an app under memory pressure; the next launch restores saved addresses, layout, selection, fold states and colors.

Hold a seat tab for its color, named palettes, Forward, Reload or the external browser. External-browser sessions are separate. Third-party sign-in depends on the provider and has not been tested.

## AI use

A local agent can discover, navigate and select seats through the bridge. The user may additionally share individual pages for reading. A single read_council call returns one result per seat with its label, source URL, status and up to 3,000 characters of rendered body text. This lets an agent compare material already open on the phone without cycling through tabs. It is a bounded text sample and may include menus or miss text beyond the limit. It does not send prompts to websites or wait for their answers. The chosen AI client decides how to handle shared results, including whether to send them to its model provider.

1. Open AI desk and tap Enable. Select the pages whose text the agent may read. Navigation clears that page’s selection. The bridge can see the current URLs of all four seats while connected.
2. Tap Copy connection. Treat that clipboard entry like a password. Use the pairing instructions in agent/README.md on the same phone or a trusted desktop.
3. Ask the connected agent to compare the shared seats and cite each URL. Press Disconnect in AI desk when finished. Re-enabling creates a new token. The Android process must stay alive; no persistent background service is installed.

## Verification and source build

The included verification.json records the tested emulator, WebView version and checks. They use local fixture responses. The Windows and Android apps have distinct binaries and independent test receipts. Physical devices, account logins and performance versus a one-tab browser have not been measured.

Open this folder in Android Studio or use Gradle 8.9, JDK 17, Android SDK 35 and Build Tools 35.0.0. Set ANDROID_HOME to the SDK directory and run:

    gradle :app:assembleDebug :app:assembleDebugAndroidTest

The application APK is in app/build/outputs/apk/debug. The other APK is an instrumentation harness. To rerun the on-device suite, use a **dedicated emulator with no personal sessions**, install both debug APKs there and run:

    adb -s EMULATOR_SERIAL shell am instrument -w -e phase write dev.dual2.council.test/dev.dual2.council.Probe
    adb -s EMULATOR_SERIAL shell am force-stop dev.dual2.council
    adb -s EMULATOR_SERIAL shell am instrument -w -e phase restart dev.dual2.council.test/dev.dual2.council.Probe

Look for PASS and INSTRUMENTATION_CODE: -1 on each run. The fixture replaces the test installation’s saved addresses and sets a cookie on a reserved test domain. The source code is MIT licensed. AndroidX WebKit and NanoHTTPD are third-party dependencies.

## v0.2 attachments and pairing

Use the attachment control on the chosen site, select a document in Android’s Files picker, and confirm. Multi-select is available when the site requests it. The website controls any subsequent upload or Send button. Selection does not forward the document to another seat. This preview covers existing documents; direct camera capture, folder picking and attachment relay are separate features.

For agents, update both the client and the APK. Disconnect the previous bridge session, enable a new one, and run the v0.2 pairing helper. The existing connection reference path is reused. On Windows the file contains a current-user DPAPI ciphertext. On macOS and Linux a supported OS credential vault is required. The APK update uses the same application ID and preview signing identity as v0.1.

See BOARD.md for priorities, implementation status and acceptance checks.
To reproduce the document-picker test on a dedicated English-language Android emulator, build the two APKs above and run python tests/test_uploads.py --serial EMULATOR_SERIAL. The test stages two small documents in the emulator Downloads folder and drives the actual Android picker.
