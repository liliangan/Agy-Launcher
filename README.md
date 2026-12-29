# Agy Launcher

English | [简体中文](./README.zh-CN.md)

Unofficial launcher for Antigravity CLI (`agy`). Launch `agy` (or any custom terminal AI CLI such as `claude` / `codex`) inside JetBrains IDE's built-in Terminal, ask questions inline via Quick Ask, and send file/multi-selection line ranges, diagnostics, or console logs directly to the terminal. Supports English and Simplified Chinese (`zh_CN`).

## Features

- **One-click / Shortcut Launch**: Open or focus the Antigravity Terminal tab via the toolbar icon, **Tools -> Agy Launcher**, or shortcut (`Alt + Shift + A` on Windows/Linux, `Option + Shift + A` on macOS).
- **Quick Ask Popup**: Press `Alt + Shift + Q` (macOS: `Option + Shift + Q`) to open an inline prompt popup with the active file/line (including multi-caret selections) attached, quick presets (Explain / Fix / Review / Tests), and instant submission.
- **Send File & Line References**: Right-click files in Project View, Editor, or Editor Tabs (or press `Alt + Shift + S` on Windows/Linux, `Option + Shift + S` on macOS) to send file paths and selected line ranges (supports multi-caret selections such as `package.json:10-16 package.json:24-29`) to the active terminal.
- **Send Diagnostics & Alt+Enter Fix**: Press `Alt + Enter` (`Option + Enter`) on any error/warning underline to ask Antigravity to fix it immediately, send diagnostics for the current line or multiple selections (`Alt + Shift + D` / `Option + Shift + D`), or batch-send all errors in the current file.
- **Send Console & Terminal Logs**: Select build errors, test failures, or stack traces in Run/Debug/Build consoles (including Vite/npm PTY consoles) or built-in Terminal tabs and send them via right-click or `Alt + Shift + L` (macOS: `Option + Shift + L`) as clean fenced blocks, automatically attaching a concise source label for named consoles/tabs while keeping default local terminals uncluttered.
- **Status Bar Context, Cache & Quota Monitor**: Passively monitors the `Antigravity` terminal and `statusLine` telemetry in two stacked rows: the top row shows context usage and cache hit rate (`Ctx --% | Cache --%`), and the second row shows the 5h and weekly remaining quota (`5h Quota --% | Weekly --%`). Features `⚠️` alerts for high context (`>= 80%`) or low quota (`<= 20%`), hover tooltip with all quota pools and reset countdowns, left-click `/context` refresh with auto-close, and right-click `/compact` compression.
- **Customizable Settings & Custom CLI Compatibility**: Configure the executable path (`agy` by default; also compatible with custom CLIs like `claude` or `codex`—`agy`-specific `--settings` injection and status bar telemetry are automatically skipped for non-`agy` executables), default arguments, terminal tab title, `@` prefix, relative paths, auto-launch, terminal focus behavior on send, and status bar monitor options under **Settings -> Tools -> Agy Launcher**.
- **Bilingual UI**: Automatically follows the IDE language (English / Simplified Chinese).

## Shortcuts

| Action | Windows / Linux | macOS |
| --- | --- | --- |
| Launch / Focus Antigravity CLI | `Alt + Shift + A` | `Option + Shift + A` |
| Quick Ask Antigravity | `Alt + Shift + Q` | `Option + Shift + Q` |
| Send File Reference to Antigravity | `Alt + Shift + S` | `Option + Shift + S` |
| Send Diagnostic / Error to Antigravity | `Alt + Shift + D` | `Option + Shift + D` |
| Send Selected Console / Terminal Log | `Alt + Shift + L` | `Option + Shift + L` |
| Fix Error / Warning via Intention | `Alt + Enter` | `Option + Enter` |

All shortcuts can be customized in **Settings -> Keymap -> Plugins -> Agy Launcher**.
