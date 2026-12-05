# Dual² Blade Edition · Council build

Extract the Windows x64 ZIP and double-click **dual2-blade.exe**. Requires Microsoft Edge WebView2 Evergreen Runtime. The app is unsigned. Python is needed only for the automated checks.

## Use the deck

**Quad** displays four live pages. **Blades** expands one page and folds its neighbors into named 40-pixel graphite rails with 5-pixel gaps. **Council** places the pages north, east, south and west around a four-section pie. Click the round control overlapping a page corner to roll its section inward. Click its lettered node beside the center to unroll it. Click the central Council button to fold all four, then click again to unroll them together. The animation moves the metal frame and sector. Each web page stays loaded in its own upright native view.

Select a header to target its blade. **Ctrl+L** selects the address bar. Enter a hostname or HTTP(S) address and press Enter. Back, Forward, Reload and Browser act on the selected page. **Alt+1–4** selects a blade. **Alt+Q**, **Alt+B** and **Alt+C** switch layouts. Palette edits blade names and colors and saves named palettes. The Browser control opens the selected address externally in Edge, Chrome or the default browser.

## Workspace and bridge

This build reuses the Windows bridge preview's per-blade profile directories under %LOCALAPPDATA%\Dual2BladeBridge. Close that preview before launching this build. On the first normal launch it can import v1's saved names, URLs, mode, colors and palettes from %LOCALAPPDATA%\Dual2Blade\workspace.json. Saved Focus layouts open as Council. The v1 shared sign-in profile stays separate. Workspace JSON includes the active blade, layout, URLs, names, palettes and individually folded petals.

The local agent bridge starts disabled. Enable it from the toolbar or native menu. Disconnect revokes access for the current agent session. [API.md](API.md) documents the five operations. The selected blade and the connection state appear in the status line and title.

## Test the Windows package

Double-click **Run Tests.cmd** in the extracted Windows package. Python 3.9+ must be on PATH. The launcher runs three checks on local fixture pages in fresh temporary profiles and writes my-shell-result.json, my-bridge-result.json and my-isolation-result.json in the package folder. Each test opens and closes the app. A final PASS means all three completed successfully.

The shell check exercises the actual toolbar, address bar, palette editor, rail spacing, four independently folding Council petals and center control. The bridge check exercises every API operation, token enforcement and revocation on the same TCP socket. The isolation check compares shared and isolated profiles at one origin across full app restarts. These tests do not sign in to external sites.

## Build from source

Use a Windows x64 machine with Rust stable (tested with 1.100.1), Visual Studio C++ Build Tools, Windows SDK, WebView2 Runtime and Python. Run .\build.ps1 from the source folder. Cargo uses the included lockfile and writes target\debug\dual2-blade.exe by default. The source ZIP contains the code, and the Windows ZIP contains the executable and double-click test launcher.

Application source is MIT licensed. The package contains dependency notices. macOS and Firefox editions are outside this Windows build.
