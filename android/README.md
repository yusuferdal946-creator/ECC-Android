# ECC for Android (Termux + APK)

Real ECC sources (v2.2.3) + an Android layer. Nothing from the original repo was deleted.

## Status (honest)
| Item | Status |
|---|---|
| 72 agents / 99 commands / 328 skills present and counted | Verified (catalog.js, build-catalog.js) |
| Termux launcher fix (`process.platform === 'android'`) | Patched + unit test passes (51/51) |
| `install-ecc-termux.sh` | Syntax-checked only; NOT run on a device |
| APK (Kotlin, no AndroidX) | Source written; NOT compiled (no Android SDK here) -> build via GitHub Actions |
| validate-skills / validate-hooks / full test suite | Not run here (no npm network); run in CI |
| Hooks, memory MCP, orchestration | Run inside Termux (Node); untested on device |
| ecc2 (Rust TUI) | Not included in APK; optional Termux build, untested |
| tkinter `ecc_dashboard.py` | Not usable on Android; use `node scripts/dashboard-web.js` |

## Use
1. Install Termux (F-Droid/GitHub). Run `bash android/termux/install-ecc-termux.sh`.
2. Install an AI CLI yourself and set your API key in Termux (never in this repo/APK).
3. Install the APK from the Actions artifact. In Termux set `allow-external-apps=true` in
   `~/.termux/termux.properties`, run `termux-reload-settings`, grant the RUN_COMMAND permission.
4. The APK shows the real catalog and sends commands to Termux only after you confirm the exact argv.
