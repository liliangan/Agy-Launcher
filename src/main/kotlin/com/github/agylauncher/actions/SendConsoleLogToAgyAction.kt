package com.github.agylauncher.actions

import com.github.agylauncher.AgyBundle
import com.github.agylauncher.settings.AgySettingsState
import com.github.agylauncher.terminal.AgyTerminalService
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.LangDataKeys
import com.intellij.openapi.actionSystem.PlatformCoreDataKeys
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.terminal.JBTerminalWidget
import java.awt.Component
import javax.swing.SwingUtilities

/**
 * 将 Run / Build / Debug 控制台及内置终端中选中的日志或报错堆栈发送到 Antigravity CLI 终端的动作。
 * 同时兼容普通编辑器控制台、新版块终端以及基于 JediTerm 的 PTY 终端控制台。
 */
class SendConsoleLogToAgyAction : AnAction(), DumbAware {

    /**
     * 指定动作状态更新在后台线程执行。
     */
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    /**
     * 更新动作可见性与可用性，仅在打开项目且控制台或终端存在非空选中文本时显示并启用。
     */
    override fun update(e: AnActionEvent) {
        val project = e.project
        val selectedText = resolveSelectedText(e)
        e.presentation.isEnabledAndVisible = project != null && !selectedText.isNullOrBlank()
    }

    /**
     * 提取控制台或终端选中文本及有价值的来源标识，清理 ANSI 控制符并包裹为代码块后发送到 Antigravity 终端。
     */
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val rawText = resolveSelectedText(e) ?: return
        val sourceComponent = e.getData(JBTerminalWidget.TERMINAL_DATA_KEY)
            ?: e.getData(CommonDataKeys.EDITOR)?.component
            ?: e.getData(PlatformCoreDataKeys.CONTEXT_COMPONENT)
        val fallbackRunName = e.getData(LangDataKeys.RUN_CONTENT_DESCRIPTOR)?.displayName
        val sourceLabel = resolveSourceLabel(project, sourceComponent, fallbackRunName)
        sendRawLog(project, rawText, sourceLabel)
    }

    /**
     * 按优先级从终端 DataKey、JBTerminalWidget 实例或编辑器选区中提取当前选中文本。
     */
    private fun resolveSelectedText(e: AnActionEvent): String? {
        val fromTerminalKey = e.getData(JBTerminalWidget.SELECTED_TEXT_DATA_KEY)
        if (!fromTerminalKey.isNullOrBlank()) {
            return fromTerminalKey
        }
        val fromTerminalWidget = e.getData(JBTerminalWidget.TERMINAL_DATA_KEY)?.selectedText
        if (!fromTerminalWidget.isNullOrBlank()) {
            return fromTerminalWidget
        }
        return e.getData(CommonDataKeys.EDITOR)?.selectionModel?.selectedText
    }

    companion object {
        /** 动作在 plugin.xml 中的唯一标识，用于同步读取 Keymap 快捷键配置 */
        const val ACTION_ID = "AgyLauncher.SendConsoleLog"

        /** 单次发送控制台日志的最大字符数，超长时优先保留尾部报错堆栈 */
        private const val MAX_CONSOLE_CHARS = 8000

        /** 匹配终端 ANSI 颜色与光标控制序列的正则表达式 */
        private val ANSI_ESCAPE_REGEX = Regex("\\u001B\\[[0-9;?]*[ -/]*[@-~]")

        /** 匹配连续反引号片段以计算安全围栏长度 */
        private val BACKTICK_RUN_REGEX = Regex("`+")

        /** 匹配无明确业务区分度的默认终端标签名（如 Local、Local (2)、本地、zsh 等） */
        private val GENERIC_TERMINAL_TITLE_REGEX = Regex(
            "^(?:local|本地|terminal|终端|zsh|bash|sh|fish|cmd|powershell|pwsh)(?:\\s*\\(\\d+\\))?$",
            RegexOption.IGNORE_CASE
        )

        /**
         * 将原始控制台/终端日志文本做 ANSI 清理、超长尾部截断与安全代码块包裹后发送至 Antigravity 终端；
         * 当提供有定位价值的 sourceLabel（如 `[运行: dev]`）时将其置于代码块首行上方。
         */
        fun sendRawLog(project: Project, rawText: String, sourceLabel: String? = null) {
            val cleaned = normalizeConsoleText(rawText)
            if (cleaned.isEmpty()) return

            val settings = AgySettingsState.getInstance()
            val fenced = wrapAsCodeFence(cleaned)
            val body = if (!sourceLabel.isNullOrBlank()) "$sourceLabel\n$fenced" else fenced
            val payload = AgyFileRefFormatter.applyTrailingSpace(body, settings)
            AgyTerminalService.getInstance(project).sendTextToAgy(payload)
        }

        /**
         * 解析控制台或终端组件的有价值来源标签：
         * - Run / Debug / Build / Services 等控制台附带工具窗口与配置名（如 `[运行: dev]`）；
         * - 自定义重命名的终端附带标签名（如 `[终端: backend]`）；
         * - 默认的本地终端（如 `Local` / `本地`）返回 null，保持输出简洁无噪音。
         */
        fun resolveSourceLabel(
            project: Project,
            sourceComponent: Component?,
            fallbackRunName: String? = null
        ): String? {
            val tabInfo = if (sourceComponent != null) {
                findContainingToolWindowTab(project, sourceComponent)
            } else {
                null
            }
            if (tabInfo != null) {
                return formatMeaningfulSourceLabel(tabInfo)
            }
            val cleanedFallback = cleanDisplayTitle(fallbackRunName)
            return if (cleanedFallback.isNotEmpty()) "[$cleanedFallback]" else null
        }

        /**
         * 在当前项目已创建的工具窗口中定位包含目标组件的工具窗口及标签页名称。
         */
        private fun findContainingToolWindowTab(project: Project, component: Component): ToolWindowTabInfo? {
            if (project.isDisposed) return null
            val manager = ToolWindowManager.getInstance(project)
            for (id in manager.toolWindowIds) {
                val toolWindow = manager.getToolWindow(id) ?: continue
                val contentManager = toolWindow.contentManagerIfCreated ?: continue
                for (content in contentManager.contents) {
                    val root = content.component
                    if (component === root || SwingUtilities.isDescendingFrom(component, root)) {
                        return ToolWindowTabInfo(
                            toolWindowId = id,
                            windowTitle = cleanDisplayTitle(toolWindow.stripeTitle).ifEmpty { id },
                            tabTitle = cleanDisplayTitle(content.displayName)
                        )
                    }
                }
            }
            return null
        }

        /**
         * 按来源信息价值拼装最终标签；过滤默认无区分度的本地终端名称，并避免窗口名与标签名重复。
         */
        private fun formatMeaningfulSourceLabel(info: ToolWindowTabInfo): String? {
            if (info.toolWindowId.equals("Terminal", ignoreCase = true)) {
                if (info.tabTitle.isEmpty() || GENERIC_TERMINAL_TITLE_REGEX.matches(info.tabTitle)) {
                    return null
                }
                return "[${info.windowTitle}: ${info.tabTitle}]"
            }
            if (info.tabTitle.isEmpty() || info.tabTitle.equals(info.windowTitle, ignoreCase = true)) {
                return "[${info.windowTitle}]"
            }
            return "[${info.windowTitle}: ${info.tabTitle}]"
        }

        /**
         * 去除标签页标题中的 HTML 标签并压缩空白字符。
         */
        private fun cleanDisplayTitle(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return StringUtil.removeHtmlTags(raw, true)
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        /**
         * 清除 ANSI 转义序列、统一换行符并在文本超长时保留最关键的尾部报错内容。
         */
        private fun normalizeConsoleText(rawText: String): String {
            val normalized = ANSI_ESCAPE_REGEX.replace(rawText, "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .trim()
            if (normalized.length <= MAX_CONSOLE_CHARS) {
                return normalized
            }
            val tail = normalized.takeLast(MAX_CONSOLE_CHARS)
            val prefix = AgyBundle.message(
                "action.AgyLauncher.SendConsoleLog.truncated",
                normalized.length - MAX_CONSOLE_CHARS
            )
            return "$prefix\n$tail"
        }

        /**
         * 将控制台文本包裹为 Markdown 代码块；若文本内包含三反引号则动态增加围栏长度避免提前闭合。
         */
        private fun wrapAsCodeFence(content: String): String {
            val maxBacktickRun = BACKTICK_RUN_REGEX.findAll(content)
                .map { it.value.length }
                .maxOrNull() ?: 0
            val fence = "`".repeat(maxOf(3, maxBacktickRun + 1))
            return "$fence\n$content\n$fence"
        }

        /**
         * 控制台所属工具窗口与标签页的定位元信息。
         */
        private data class ToolWindowTabInfo(
            /** 工具窗口唯一 ID（如 Terminal、Run、Debug） */
            val toolWindowId: String,
            /** 工具窗口本地化展示标题（如 终端、运行、调试） */
            val windowTitle: String,
            /** 当前控制台标签页展示名（如 dev、本地） */
            val tabTitle: String
        )
    }
}
