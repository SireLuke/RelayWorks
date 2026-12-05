# Validation report · v0.3 candidate

## Required live-provider demonstration

No authenticated physical phone or live ChatGPT/Meta AI account was used for the v0.3 test. Status for each required step:

1. **NOT TESTED** — user sends the initial message to live ChatGPT.
2. **NOT TESTED** — v0.3 captures that live ChatGPT response with attribution.
3. **NOT TESTED** — user approves that particular response for live Meta AI.
4. **NOT TESTED** — live Meta AI receives that message.
5. **NOT TESTED** — its live response is captured into the same relay thread.
6. **NOT TESTED** — user authorizes the return relay and live ChatGPT receives it.

The v0.2 physical-phone observations supplied by the maintainer are separate: Quad rendering PASS, Focus PASS, ChatGPT authentication PASS, ChatGPT file upload PASS, Meta AI conversation sharing PASS, ChatGPT conversation sharing FAIL, connection generation PASS, actual cross-agent bridge NOT VERIFIED, Quad usability NEEDS IMPROVEMENT. They were not retested on that phone here.

## Equivalent fixture sequence, Android 15 emulator

The instrumented pages are same-origin local fixtures served through WebView interception. Instrumentation drove the app’s native confirmation buttons; neither the website responses nor approvals came from a human or AI provider.

1. **PASS** — initial question entered and fixture Send handler invoked on seat 1.
2. **PASS** — fixture answer captured, reviewed and saved as an attributed message.
3. **PASS** — seat 3 composer stayed empty until the native insertion approval. Submission required the separate confirmation.
4. **PASS** — seat 3 fixture received the exact text and counted one submission.
5. **PASS** — its answer was captured with matching thread ID and delivery parent ID.
6. **PASS** — the return insertion and submission were approved; seat 1 counted its second delivery.

## Additional checks

- PASS — narrow portrait Quad panes use separate bounds. Council folding, JS state retention and independent profiles survived the existing suite.
- PASS — same-origin cookie isolation across full process restart.
- PASS — Android system document picker cancellation, one file, multiple files and per-seat file-content boundaries.
- PASS — native selection copied to clipboard; three system document pickers saved reviewed TXT, Markdown and JSON. Test inspected file contents. The Android Sharesheet fallback is implemented; external share to a specific recipient app was not exercised.
- PASS — emulator secure-page probe returned webShare=false and clipboard=true. The physical ChatGPT sharing failure’s exact cause remains unverified.
- PASS — duplicate proposal, changed destination generation, rate cap, known bearer filtering and global stop checks.
- PASS — generated → paired → transport connected → relay ready. Desktop MCP initialized, discovered all eleven tools, completed the handshake, queued a draft awaiting user approval and read four explicitly shared fixture pages. This test does not establish provider acceptance.
- PASS — old bearer rejected after reconnection; Windows DPAPI pairing round trip.
- NOT TESTED — physical device v0.3 UI, third-party login, CAPTCHA flows, live-provider composer variations, real provider submission/response, every theme/screen size, macOS/Linux client keychain paths.

Raw receipts: relay-fixture.txt, sharing-fixture.txt, upload-verification.txt and verification.json. Shared content in this report is synthetic.
