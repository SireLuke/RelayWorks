# Dual² local bridge API v1

Enable the bridge in the native Windows menu. Read endpoint and token from %LOCALAPPDATA%\Dual2BladeBridge\connection.json for the current session. Each enable after a disconnect generates a fresh secret. The app listens only on 127.0.0.1, using an OS-assigned port. The connection file is private to the local user under the normal Windows profile permissions. Anyone able to read that file can operate the enabled bridge.

Send POST /v1 with Authorization: Bearer TOKEN, Content-Type: application/json and Content-Length (maximum 8192 bytes). Every operation requires the bearer token. Requests with an Origin header or an unexpected Host are rejected. The API is intended for a local process.

- {"action":"get_state"} returns active_blade, layout and four blades with their one-based indices, names and current URLs.
- {"action":"activate_blade","blade":2} selects and focuses blade 2.
- {"action":"set_layout","layout":"Council"} selects Quad, Blades or Council.
- {"action":"navigate","blade":1,"url":"https://example.org/"} starts navigation in place and preserves selection.
- {"action":"open_in_blade","blade":3,"url":"https://example.org/"} starts navigation and selects the target.

Successful mutations return {"ok":true}. Navigation success means the browser accepted the navigation request. Read get_state to observe the resulting URL after loading or redirection. URL inputs must be absolute HTTP(S) addresses with no embedded credentials.

## Example in PowerShell

    $session = Get-Content "$env:LOCALAPPDATA\Dual2BladeBridge\connection.json" -Raw | ConvertFrom-Json
    Invoke-RestMethod -Method Post -Uri $session.endpoint -Headers @{ Authorization = "Bearer " + $session.token } -ContentType application/json -Body '{"action":"get_state"}'

## Disconnect and audit

Disconnect revokes the session on the same UI thread that authorizes and applies commands. A request processed after revocation gets 403, including on a previously authorized keep-alive socket. Completed actions are retained. The endpoint can remain reachable while disabled. A new session invalidates the old bearer token. Missing or invalid credentials while enabled return 401. Unknown actions, blades, layouts and invalid URLs return 400.

The app appends timestamped JSON lines to actions.jsonl in the same folder. It records bridge enables, disconnects, validated action attempts, completions and dispatch rejections, without recording URLs or credentials. It is an ordinary local user-owned file. The visible session indicator reports successful authentication since the last enable. Explicit Disconnect or exiting the app ends the session.

