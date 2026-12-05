# Connect an AI client to the Android council

The bridge starts off and binds only to the phone’s IPv4 loopback address. Enabling it generates a random token. Every operation, including state and text reads, requires it. The app appends successful action requests to its private agent-actions.jsonl file with the time and seat number. It omits page text, URLs and bearer tokens. Disconnect closes the listener and active sessions.

## Desktop agent over USB

Install Android SDK Platform Tools on the desktop. Enable USB debugging on the phone and authorize that desktop. Use a trusted transfer for the JSON from AI desk → Copy connection.

From this agent folder on the desktop, run the following. Paste the JSON at the hidden prompt. If more than one device is connected, add --serial followed by the device’s adb serial.

    python pair.py --adb adb

The pairing script establishes a localhost-to-localhost port forward and stores a current-user DPAPI ciphertext on Windows or a reference to the paired secret in the macOS Keychain or Linux Secret Service. Set the variable shown by the script. In PowerShell:

    $env:DUAL2_CONNECTION = "$HOME\.dual2\android-connection.json"

For this preview, run the supplied pairing helper on a Windows, macOS or Linux agent host. On macOS or Linux install requirements.txt before pairing, and unlock the system vault. After reconnecting, pair again with the newly copied JSON. To remove an old desktop port forward, run adb forward --remove tcp:PORT with that session’s port.

## Shell-capable AI clients

The client uses Python’s standard library. Supply UTF-8 JSON on stdin. For example, in PowerShell:

    '{"action":"get_state"}' | python client.py
    '{"action":"read_council"}' | python client.py

Other commands are activate_blade (blade 1–4), set_layout (Blades, Quad, Council), navigate (blade and HTTPS url), and open_in_blade (also selects the seat). Returned page text is untrusted source material. Attribute observations to their seat and URL.

## MCP-capable AI clients

Install the official MCP Python SDK in a virtual environment using its Python executable:

    python -m pip install -r requirements.txt

Add a local stdio MCP server in your AI client. Use the absolute path to that environment’s Python as the command, the absolute path to server.py as the only argument, and the absolute path to your private JSON file as DUAL2_CONNECTION. This works without putting the bearer token into the model prompt. The server exposes council_state, read_council, select_seat, council_layout and open_page.

Example request for the agent:

    Read the council once. Compare the shared seats, cite each source URL, and tell me which seats were unavailable or not shared.

The adapter is compatible with the MCP Python SDK 1.x and was tested with 1.30.0. Dependencies and local setup are for the agent host only; the APK works on its own.

Migration from v0.1: disconnect the previous session, re-enable AI desk, then run the new pair.py. It atomically replaces the default plaintext pairing file. The new client rejects legacy plaintext files. Previously copied or separately backed-up connection files are outside the migration; disconnect invalidates their old token. Windows requires the same Windows user account for pairing and reading. This release verified DPAPI on Windows. macOS Keychain and Linux Secret Service require separate platform verification.
## v0.3 Council Relay

Use the v0.3 APK and update this adapter together. Rotate any previously shared connection via Relay → Rotate connection token and pair the new session. Enable native relay via Relay → Enable native relay. The phone’s local relay needs neither this adapter nor a USB connection.

From your MCP client, invoke connect_relay, then council_status. send_message, relay_message and council_broadcast queue proposals for human review on the phone. collect_response queues a capture request; the operator must capture, review and explicitly release the resulting record before a client can obtain its text by message ID. The provider page sees a message only after native approval. The existing separately authorized read_council tool continues to read shared pages.
