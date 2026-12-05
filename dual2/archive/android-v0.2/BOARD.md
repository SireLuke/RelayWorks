# Dual² v0.2 development board

Android is the first implementation target. The current milestone is attaching research files to one seat and protecting the agent pairing secret. Each later item has an acceptance check that can be run independently.

## P0 · Per-seat file uploads

**Passed on an Android 15 emulator.** A file input in a live WebView opens Android’s system document picker. The page advertises accepted file types and whether several files are allowed. Canceling completes the request without an attachment. Only the originating callback receives the chosen content URIs. Switching pages invalidates the request. The app requests no broad storage permission. For this milestone, a research file for two seats is selected separately in each.

Acceptance: open a real HTML file input, cancel once, select one document, then select two on another seat. Read the fixture bytes in the requesting pages and verify that the other inputs remain empty. Track provider-specific upload completion as a separate physical-phone check.

## P0 · Secure endpoints and credentials

**Agent pairing implemented; provider configuration planned.** Loopback and bearer authentication apply to every bridge operation. Android keeps the bridge secret in memory. The desktop client protects saved pairings with current-user Windows DPAPI or an OS credential vault. A legacy plaintext pairing must be replaced. Access to the system clipboard during explicit pairing is separate from encrypted storage. Bridge logs omit tokens, page contents and URLs.

Next acceptance: store any future provider secret in Android Keystore-backed encrypted storage; keep secrets out of endpoint URLs, exports and logs; require explicit user approval for dispatch; prove revocation on an already-connected client. The current website blades use provider-managed browser sessions. Their sign-in cookies belong to their respective WebView profiles.

## P1 · Per-pane endpoints, palettes and persistence

- **Independent endpoint configuration — planned.** Saved page addresses already exist. Add named endpoint profiles per seat with independent auth references. Changing one bench must leave the other three intact.
- **Color palettes — partial.** Four per-blade colors, named palette save/apply and the metallic green default exist. Add complete presets: **OG Xbox** (metallic green and gloss black), **360 Blades** (silver, lime and translucent white), **Quantum** (deep indigo, violet and cyan), **Obsidian** (black and gunmetal), and **Custom** (colors, opacity and metallic effects).
- **Persistent layout and theme — partial.** Android saves layout, selection, fold states, page addresses, colors and named palettes. Add a versioned theme format and verify the new effects and preset selection survive restart and upgrade.

## P2 · Authorized exchange

- **Clipboard and attachment relay — planned.** Preview the payload and destination seats, then confirm the dispatch. Test cancellation, missing files and per-destination failure. File picker access alone grants no relay authority.
- **Inter-agent messaging — planned.** Show the sender, recipient and exact outbound message before sending. Verify destination scoping and cancellation. The existing read_council tool is a read operation; it does not send messages between agents.

## P3 · Research history and navigation

- **Shared research ledger and provenance — planned.** Record message IDs, source seat, timestamps, attachment references and dispatch outcomes locally. Distinguish agent-generated text from source evidence.
- **Xbox 360–inspired blade navigation — planned.** Extend the current folding Council animation with blade transitions and reduced-motion support. Verify page state survives every transition.

