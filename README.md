# StuGem (Phase 1 — v0.1.0)

Native Android developer IDE built with Kotlin, Jetpack Compose (Material 3 high-density dark theme), an embedded localhost-only MCP/HTTP/WebSocket bridge daemon, workspace diff and checkpoint engine, built-in code editor/terminal, and a 1-tap GitHub Push to GitHub Actions auto-build pipeline.

- **Version:** `0.1.0` (`versionCode = 1`)
- **Code-Writing Engine:** Hybrid browser workflow via external AI Studio (daily quota resets in browser; StuGem uses **zero** Antigravity quota and runs **no** coding CLI or browser automation)
- **Authentication:** Zero in-app Google sign-in gate; one-time GitHub login triggers only on your first tap on **Push to GitHub** and is stored in Android Keystore (`AES-256-GCM`).

---

## Architecture

```
+-------------------------------------------------------------------------+
|                        StuGem Android App (:app)                        |
|   Jetpack Compose High-Density Dark IDE (Chat/Files/Code/Term/Git/MCP)  |
|                                                                         |
|   Prompt Composer  ---> Chrome Custom Tab ---> https://aistudio...      |
|   Code Importer    <--- Paste / SAF Files <--- User taps Run once       |
|   1-Tap Push Gate  ---> GitHub REST API   ---> GitHub Actions APK/AAB   |
|   Web Preview      ---> Localhost WebView (127.0.0.1 strictly only)     |
+------------------------------+------------------------------------------+
                               | HTTP / WebSocket (Bearer Token)
                               v
+-------------------------------------------------------------------------+
|               Local Bridge Server (:bridge-server)                      |
|      Bound strictly to 127.0.0.1:<port> • Zero Coding CLI Engines       |
|  - GET  /health           (v0.1.0, versionCode 1, cliSupervisor: false) |
|  - POST /mcp              (JSON-RPC 2.0 MCP for Muse / Claude Code)     |
|  - GET  /ws/events        (RFC 6455 live event broadcast)               |
|  - POST /api/shell        (Command Permission Gate + local shell)       |
|  - GET  /preview/<id>/*   (Local workspace static web preview)          |
+------------------------------+------------------------------------------+
                               |
                               v
+-------------------------------------------------------------------------+
|       :core:workspace + :core:bridge-client                             |
|  - Path-confined workspace file tree & multi-file block importer        |
|  - Automatic pre-turn CheckpointEngine with 1-tap Restore               |
|  - Pure-Kotlin LocalGitEngine (user identity only, zero AI attribution) |
|  - WorkflowGateStateMachine (Start-Gate / Command Gate / Push Gate)     |
+-------------------------------------------------------------------------+
```

---

## Project Modules

| Module | Responsibility |
| :--- | :--- |
| `:app` | Jetpack Compose 6-tab IDE, Settings, Localhost Web Preview, Chrome Custom Tabs launcher, Android Keystore token storage, GitHub OAuth Device Flow + REST client |
| `:core:workspace` | File CRUD with path confinement, LCS unified diff engine, automatic checkpoint snapshot/restore, local Git engine, Android/Web scaffolds, Start/Command/Push gate state machine |
| `:core:bridge-client` | Strict localhost OkHttp + WebSocket client, Moshi payload models, unified diff & honest quota parsers |
| `:bridge-server` | Embedded & standalone localhost-only (`127.0.0.1`) HTTP/1.1 + RFC 6455 WebSocket + MCP JSON-RPC 2.0 server, local shell runner, Start-Gate scheduler |

---

## Setup: AI Studio, GitHub & Signed Release CI

1. **AI Studio (Code Writing):**
   - No API key or Google sign-in is required inside StuGem.
   - Type an instruction in the **Chat** tab, tap **Copy & Open AI Studio**, sign into your Google account once in Chrome Custom Tabs if prompted by the browser, paste, and tap **Run**.
   - Return to StuGem, tap **Import Code** (paste or pick downloaded files via SAF), review collapsible File Diff Cards, and test or restore checkpoints.
2. **First-Time GitHub Push:**
   - Tap **Push to GitHub** on the `Build Complete — Push to GitHub?` banner in **Chat** or **Git**.
   - On your very first push, StuGem opens the one-time **GitHub Sign-In** modal (supports GitHub OAuth Device Flow via browser or a Personal Access Token with `repo` + `workflow` scopes).
   - The token is encrypted with Android Keystore (`AES-256-GCM`). Every subsequent push executes on a single tap without re-authenticating (and cleanly prompts re-auth if a token is revoked or expires).
   - If the target repository does not exist, StuGem creates it via GitHub REST API, commits using only your configured Git author name & email, pushes all workspace files (including `.github/workflows/build.yml` for Android projects), and monitors the GitHub Actions run for APK/AAB download links.
3. **GitHub Actions Signing Secrets (Fail-Closed):**
   Configure these repository secrets in GitHub Settings -> Secrets and variables -> Actions:
   - `KEYSTORE_BASE64`: Base64-encoded `.jks` upload keystore (`base64 -w0 my-upload-key.jks`)
   - `STORE_PASSWORD`: Keystore password
   - `KEY_PASSWORD`: Key password (for alias `upload`)
   If any signing secret is missing, `.github/workflows/build.yml` fails closed with exit code `1`.

---

## Honest Phase 1 Limitations

- **One Manual Run Tap:** Code generation occurs in AI Studio inside Chrome Custom Tabs (one manual tap on Run per build). StuGem does not automate the AI Studio web UI and does not run any local coding CLI.
- **Sideloaded APK / Manual Play Store Upload:** GitHub Actions produces signed APK/AAB artifacts for download. Publishing to Google Play remains a manual user step; StuGem never auto-publishes.
- **Phase 1 Scope:** On-phone Gradle compilation, Connect-to-PC sync, and Play Store listing automation are intentionally excluded from `v0.1.0`.

---

## Screenshots Guide

See [`docs/screenshots/README.md`](docs/screenshots/README.md) for the 14-shot capture guide covering onboarding, Prompt Composer, Diff Cards, Checkpoints, Code Editor, Localhost Preview, Git/Actions, MCP, and Settings.

---

## Manual Test Checklist (Phase 1 v0.1.0)

- [ ] **Fresh install:** Opens straight into the dark IDE workspace after the brief setup check (no Linux environment download, no in-app Google sign-in gate, no GitHub login gate).
- [ ] **Prompt Composer -> AI Studio Custom Tab:** Type `"build me a calculator app"`, submit prompt, verify automatic checkpoint created, tap **Copy & Open AI Studio**, verify AI Studio opens in Chrome Custom Tabs (never WebView), and tap **Run**.
- [ ] **Import, Diffs, Command Gate, Checkpoint Undo & Preview:**
  - Tap **Import Code**, paste returned multi-file blocks (or pick files via SAF), and verify collapsible syntax-highlighted File Diff Cards (`+lines / -lines`, badge) appear cleanly without raw terminal dumps.
  - Trigger `/test` or run a command in **Term**; verify Command Permission Gate card appears with **Approve & Run** and **Deny** buttons under default settings.
  - Tap **Restore Last Checkpoint** and verify workspace files revert accurately.
  - Open **Web Preview** on a web project and verify `http://127.0.0.1:<port>/preview/...` loads locally and blocks external domains.
- [ ] **1-Tap Push Permission Gate -> GitHub Actions APK Link:**
  - Confirm no push runs until explicitly tapping **Push to GitHub** on the `Build Complete — Push to GitHub?` card.
  - Complete the one-time GitHub login on first push; confirm repository auto-creation (when new), commit author matches your configured Git name/email with zero AI attribution, push succeeds, and live GitHub Actions build monitor surfaces the APK/AAB download link.
- [ ] **MCP Server & Start-Gate:** Open **MCP** tab, verify `127.0.0.1` status (`v0.1.0`, CLI supervisor disabled), copy/rotate bearer token, connect a local MCP client, and verify Start-Gate schedule toggles.
