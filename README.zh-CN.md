# Agy Launcher

[English](./README.md) | 简体中文

Antigravity CLI（`agy`）的非官方 IDE 辅助启动插件。在 JetBrains IDE（如 WebStorm）内置终端中快速启动 `agy`（同时兼容自定义为 `claude`、`codex` 等其他终端 CLI），支持 Quick Ask 快捷提问浮窗，以及发送文件路径与多光标选区行号、报错诊断和控制台日志。插件界面支持英文与简体中文（`zh_CN`）。

## 主要功能

- **一键 / 快捷键启动**：通过主工具栏图标、顶部菜单 **Tools -> Agy Launcher**（或中文界面 **工具 -> Agy Launcher**），或快捷键（Windows/Linux：`Alt + Shift + A`，macOS：`Option + Shift + A`）打开或聚焦 Antigravity 终端标签页。
- **快捷提问浮窗（Quick Ask）**：按 `Alt + Shift + Q`（macOS：`Option + Shift + Q`）在编辑器内呼出轻量提问框，自动附带当前文件/选区（含多光标多选区）行号引用，内置「解释代码 / 修复问题 / 代码审查 / 生成单测」预设，按 `Enter` 直接提交执行。
- **发送文件与行号引用**：在项目视图（Project View）、编辑器（Editor）或编辑器标签页右键菜单中点击发送（或按 Windows/Linux：`Alt + Shift + S`，macOS：`Option + Shift + S`），将文件路径及选中行号范围（支持多光标多选区，如 `package.json:10-16 package.json:24-29`）写入终端。
- **报错诊断发送与 Alt+Enter 快速修复**：在编辑器报错或警告波浪线上按 `Alt + Enter`（macOS：`Option + Enter`）可直接选择「交给 Antigravity 修复此问题」并自动提交；也支持右键发送当前行/多选区报错（`Alt + Shift + D` / `Option + Shift + D`）或一键汇总发送当前文件全部报错。
- **发送控制台 / 终端报错日志**：在 Run / Debug / Build 控制台（含 Vite / npm PTY 控制台）或内置终端标签页选中报错输出或堆栈，右键或按 `Alt + Shift + L`（macOS：`Option + Shift + L`）即可清理 ANSI 控制符并以代码块形式发送至 Antigravity；对具名运行控制台与自定义终端自动附带简洁来源标识，默认本地终端保持纯净。
- **状态栏上下文、命中缓存与额度监控**：在底部状态栏以两行堆叠形式展示：第一行实时显示上下文占用率与命中缓存（中文：`上下文 --% | 命中缓存 --%`，英文：`Ctx --% | Cache --%`），第二行独立显示当前模型对应的 5h 剩余额度与周剩余额度（`5h额度 --% | 周额度 --%` / `5h Quota --% | Weekly --%`）；上下文达 `80%` 以上或额度低于 `20%` 时显示 `⚠️` 预警，鼠标悬停可查看全部配额池详情及刷新倒计时，左键刷新 `/context` 并自动关闭弹窗，右键可弹出菜单一键执行 `/compact` 压缩。
- **可自定义设置与第三方 CLI 兼容**：可在 **Settings -> Tools -> Agy Launcher** 中配置可执行文件路径（默认 `agy`，也可改为 `claude`、`codex` 等其他终端 CLI；非 `agy` 命令将自动跳过 `--settings` 注入与 Agy 专属状态栏监控）、默认启动参数、终端标签页标题、`@` 前缀、相对路径、行号附带、末尾空格、自动拉起、发送后是否切换焦点及状态栏监控开关。
- **中英文双语界面**：随 IDE 语言环境自动切换英文或简体中文。

## 快捷键

| 功能 | Windows / Linux | macOS |
| --- | --- | --- |
| 启动 / 聚焦 Antigravity CLI | `Alt + Shift + A` | `Option + Shift + A` |
| 快速提问 Antigravity（Quick Ask） | `Alt + Shift + Q` | `Option + Shift + Q` |
| 发送文件引用到 Antigravity | `Alt + Shift + S` | `Option + Shift + S` |
| 发送报错 / 诊断信息到 Antigravity | `Alt + Shift + D` | `Option + Shift + D` |
| 发送控制台 / 终端选中日志到 Antigravity | `Alt + Shift + L` | `Option + Shift + L` |
| 报错行快速修复（Intention） | `Alt + Enter` | `Option + Enter` |

所有快捷键均可在 **Settings -> Keymap -> Plugins -> Agy Launcher** 中自定义。
