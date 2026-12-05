# Dual² v0.3 · Council Relay

**Android maintainer-review candidate.** Extend-in-place successor to v0.2. Same package ID, independent WebView profiles, upload handlers and signing identity. The v0.2 APK and source archives remain available separately. Google Play publication and maintainer certification are pending.

## On the phone

Install the v0.3 update over the v0.2 preview. Open **Relay → Enable native relay**. Native relays use the Android activity and four existing WebViews; a desktop, USB cable, MCP client and generated connection token are optional.

1. Type your initial question and send it in the ChatGPT website. Wait for the answer to finish.
2. Select the desired answer, then use **Dual² Relay** in Android’s text-selection menu. Alternatively open **Relay → Collect response**. Review and edit the captured text. If the site exposes no assistant-message marker, the fallback contains a visible page excerpt; remove unrelated text.
3. Tap **Choose recipients**, select Meta AI and review the exact outgoing text and recipient. **Insert draft** writes into an eligible empty composer. To inspect the receipt, open **Relay → Review messages**.
4. Submit manually in the website, or select the inserted message, choose **Review submission**, and confirm **Press site Send**. A receipt saying “submit requested” means a visible button was invoked. Verify that the website actually shows the sent message.
5. When Meta AI has finished responding, open that delivery receipt and choose **Collect reply**. Review and save the capture. Starting from the delivery receipt keeps the reply in the same relay thread.
6. Choose **Relay capture**, select ChatGPT, then review insertion and submission again. Verify actual receipt in the destination website.

If a page has multiple candidate editors, focus the intended empty composer and start a fresh review as appropriate. Existing drafts are preserved. Use **Copy for manual paste** on an unsuccessful approved insertion when needed. The user can always send directly through the service UI.

**Global stop:** hold the Relay toolbar button, or use Relay → Stop all relays. This cancels pending work and disconnects the external bridge. Already submitted provider messages cannot be recalled.

## Other controls

- **Dual² Share:** available under Relay or by holding a seat tab. Copy selected text, share a reviewed current page address, share a text excerpt, export it as TXT/Markdown/JSON, or relay selected text.
- **Layouts:** Quad presents four full-width strips in narrow portrait windows under 520dp; larger or landscape windows use a 2×2 grid. Focus and Blades retain full-width single-seat browsing. Council retains the radial fold controls. The upload picker still supports cancellation and single or multiple files.
- **Palettes:** hold a seat tab → Theme presets. OG Xbox is the default. 360 Blades, Quantum and Obsidian supply four-color presets. Individual color changes and saved named palettes remain available.
- **External agent:** enable native relay on the phone, then enable AI desk, copy a fresh connection and pair the v0.3 client. Run connect_relay to check the challenge and transport. The readiness indicator describes the app protocol; live provider delivery has its own receipts.

See ARCHITECTURE.md, SECURITY.md, TEST-RESULTS.md, KNOWN-LIMITATIONS.md and CHANGELOG.md.

## Build and rerun

Use Gradle 8.9, JDK 17, Android SDK 35 and Build Tools 35.0.0:

    gradle :app:assembleDebug :app:assembleDebugAndroidTest

Install the two generated APKs on a **dedicated emulator** with no personal sessions. Run the relay fixture:

    adb -s EMULATOR_SERIAL shell am instrument -w -e phase relay dev.dual2.council.test/dev.dual2.council.Probe

Run tests/test_uploads.py and tests/test_sharing.py with --serial EMULATOR_SERIAL and the optional --adb executable path. The export test expects an English-language, clean Downloads folder. Run instrument phases write and restart with an intervening am force-stop dev.dual2.council for the same-origin cookie persistence test. The bundled APK is debug-signed. A local rebuild uses your own key and may require a separate test installation.
