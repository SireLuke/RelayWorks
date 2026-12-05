# Council Relay architecture

## Native relay

Deck owns the same four isolated WebViews, navigation state and upload callbacks as v0.2. Relay operates on the Android UI thread, whether a proposal originates from the phone or authenticated MCP transport. There is no HTTP dependency in the phone-to-phone-seat path.

A reviewed capture has an independent UUID and a local thread UUID. Each recipient gets its own message UUID, source and destination attribution, page-generation binding, creation timestamp, authorization state, delivery state and parent ID. A reply collected from the delivery receipt inherits its thread and links back to that receipt. Source attribution identifies the seat the user selected; it does not cryptographically identify the provider or prove that an assistant authored some text. Metadata exposed to clients contains hosts; full captured text requires separate release.

Control flow: capture or compose → review recipients and body → pending receipt per destination → native insertion approval → composer adapter → inserted or actionable failure. Submission is a separate native confirmation and rechecks the exact draft and address. Collection and onward relay each need user action. The last 80 session records are held in memory. A process restart ends the ledger.

The composer adapter interacts with visible HTML textareas or contenteditable elements. It uses the focused eligible editor or a single unambiguous editor. Submission requires a single identifiable enabled Send button and an unchanged draft. DOM insertion, button invocation, provider acceptance and response capture are distinct events. There is no private provider API, session-cookie extraction, login automation or background agent-to-agent chain.

## MCP and readiness

The existing get_state, read_council, activate_blade, set_layout, navigate and open_in_blade HTTP operations remain available. The local stdio adapter adds these tools:

- **connect_relay** calls pair_client, receives a fresh challenge, confirms it over the bearer-authenticated transport and, when the user enabled native relay, calls relay_probe.
- **send_message** proposes one text draft. **council_broadcast** proposes the same reviewed text for a set of recipients.
- **relay_message** takes a captured message ID and proposes new destinations. Every destination needs native approval.
- **collect_response** takes a seat number and creates a collection request. After the user reviews the capture and chooses “Release to client,” call again with the resulting capture ID to read it.
- **council_status** returns the pending count and per-message attribution and status. It omits message bodies.

**Offline** means no local HTTP listener. **Connection generated** means a listener and bearer token exist. **Client paired** follows an authenticated pairing request. **Transport connected** follows confirmation of the current challenge. **Relay ready** follows an authenticated local relay probe while native relay is enabled. **Error** reports bridge startup failure. After 60 seconds without authenticated activity, transport confirmation expires. Re-run connect_relay to refresh it. The native relay can operate with external transport Offline.

## Sharing and layout

Sharing uses Android ClipboardManager, ACTION_SEND with a chooser, and ACTION_CREATE_DOCUMENT. Export callbacks use a distinct request code from uploads. The app exposes selection actions without granting remote pages an Android JavaScript interface. The native Quad renderer computes bounds from the measured stage, assigns odd remainder pixels to the final row/column, and removes redundant pane headers on short Quad stages.
