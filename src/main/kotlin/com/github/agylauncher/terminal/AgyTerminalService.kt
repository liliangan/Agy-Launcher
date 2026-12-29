package com.github.agylauncher.terminal

import com.github.agylauncher.settings.AgySettingsState
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.content.Content
import com.intellij.util.concurrency.AppExecutorUtil
import com.jediterm.terminal.TerminalMode
import com.jediterm.terminal.model.JediTerminal
import org.jetbrains.plugins.terminal.ShellTerminalWidget
import org.jetbrains.plugins.terminal.TerminalToolWindowFactory
import org.jetbrains.plugins.terminal.TerminalToolWindowManager
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit

/**
 * Antigravity 内置终端管理服务。
 * 负责启动/聚焦目标终端标签页、向终端写入指令与上下文，以及查找活跃的终端控件。
 */
@Service(Service.Level.PROJECT)
class AgyTerminalService(private val project: Project) {

    private val logger = Logger.getInstance(AgyTerminalService::class.java)
    private var trackedWidgetRef: WeakReference<ShellTerminalWidget>? = null

    /**
     * 在内置终端中启动或聚焦 Antigravity CLI 标签页。
     */
    fun launchOrFocus() {
        val settings = AgySettingsState.getInstance()
        val manager = TerminalToolWindowManager.getInstance(project)
        val toolWindow = ToolWindowManager.getInstance(project)
            .getToolWindow(TerminalToolWindowFactory.TOOL_WINDOW_ID)

        val isAgy = isAgyExecutable(settings.commandPath)
        val existingContent = findAgyContent(manager, settings.terminalTabTitle)
        if (existingContent != null) {
            val existingWidget = TerminalToolWindowManager.getWidgetByContent(existingContent) as? ShellTerminalWidget
            if (existingWidget != null && isAgy) {
                AgyMetricsService.getInstance(project).activateSession(existingWidget)
            }
            toolWindow?.activate {
                manager.toolWindow?.contentManager?.setSelectedContent(existingContent, true)
            }
            return
        }

        val workingDir = project.basePath ?: System.getProperty("user.home")
        val metricsService = AgyMetricsService.getInstance(project)
        if (isAgy) {
            metricsService.suppressStartupWindow()
        }
        val widget = manager.createLocalShellWidget(workingDir, settings.terminalTabTitle)
        trackedWidgetRef = WeakReference(widget)
        if (isAgy) {
            metricsService.activateSession(widget)
        }
        val fullCommand = buildLaunchCommand(settings, metricsService, isAgy)

        try {
            widget.executeCommand(fullCommand)
        } catch (e: IOException) {
            logger.warn("Failed to execute CLI command: $fullCommand", e)
        }
    }

    /**
     * 向 Antigravity 终端写入文本；支持控制是否切换焦点至终端，以及写入后是否自动发送回车提交。
     * 若目标终端尚未启动且配置允许自动拉起，则先启动 CLI 并等待主提示符就绪后再写入。
     */
    fun sendTextToAgy(
        text: String,
        focusTerminal: Boolean = AgySettingsState.getInstance().focusTerminalOnSend,
        autoSubmit: Boolean = false
    ) {
        if (text.isBlank()) return
        val settings = AgySettingsState.getInstance()
        val manager = TerminalToolWindowManager.getInstance(project)
        val toolWindow = ToolWindowManager.getInstance(project)
            .getToolWindow(TerminalToolWindowFactory.TOOL_WINDOW_ID)

        val existingContent = findAgyContent(manager, settings.terminalTabTitle)
        if (existingContent != null) {
            sendToExistingContent(manager, toolWindow, existingContent, text, focusTerminal, autoSubmit)
            return
        }

        if (!settings.autoStartIfNotRunning) return
        launchAndSendWhenReady(manager, settings, text, autoSubmit)
    }

    /**
     * 向已存在的 Antigravity 终端标签页写入文本；按 focusTerminal 决定是否激活终端工具窗口。
     */
    private fun sendToExistingContent(
        manager: TerminalToolWindowManager,
        toolWindow: ToolWindow?,
        existingContent: Content,
        text: String,
        focusTerminal: Boolean,
        autoSubmit: Boolean
    ) {
        val widget = TerminalToolWindowManager.getWidgetByContent(existingContent) as? ShellTerminalWidget
            ?: return
        if (focusTerminal && toolWindow != null) {
            toolWindow.activate {
                manager.toolWindow?.contentManager?.setSelectedContent(existingContent, true)
                deliverPayload(widget, text, autoSubmit)
            }
            return
        }
        if (toolWindow != null && toolWindow.isVisible) {
            manager.toolWindow?.contentManager?.setSelectedContent(existingContent, false)
        }
        deliverPayload(widget, text, autoSubmit)
    }

    /**
     * 新建目标终端并启动配置的 CLI，在后台轮询直到输入界面就绪（或超时兜底）后再写入文本。
     */
    private fun launchAndSendWhenReady(
        manager: TerminalToolWindowManager,
        settings: AgySettingsState,
        text: String,
        autoSubmit: Boolean
    ) {
        val workingDir = project.basePath ?: System.getProperty("user.home")
        val isAgy = isAgyExecutable(settings.commandPath)
        val metricsService = AgyMetricsService.getInstance(project)
        if (isAgy) {
            metricsService.suppressStartupWindow()
        }
        val widget = manager.createLocalShellWidget(workingDir, settings.terminalTabTitle)
        trackedWidgetRef = WeakReference(widget)
        if (isAgy) {
            metricsService.activateSession(widget)
        }
        val fullCommand = buildLaunchCommand(settings, metricsService, isAgy)

        try {
            widget.executeCommand(fullCommand)
            ApplicationManager.getApplication().executeOnPooledThread {
                val shouldDeliver = waitForTerminalReady(widget, isAgy)
                if (!shouldDeliver || project.isDisposed) return@executeOnPooledThread
                ApplicationManager.getApplication().invokeLater {
                    if (!project.isDisposed) {
                        deliverPayload(widget, text, autoSubmit)
                    }
                }
            }
        } catch (e: IOException) {
            logger.warn("Failed to start CLI and send text", e)
        }
    }

    /**
     * 在后台线程轮询终端就绪状态：
     * - 对 `agy` 精准等待主提示符 `? for shortcuts` 渲染完成；
     * - 对其他自定义 CLI（如 `claude`、`codex`）在最小启动窗口后检测 Bracketed Paste 交互模式开启，并采用较短兜底超时。
     */
    private fun waitForTerminalReady(widget: ShellTerminalWidget, isAgy: Boolean): Boolean {
        val startedAtMs = System.currentTimeMillis()
        val timeoutMs = if (isAgy) READY_TIMEOUT_MS else CUSTOM_CLI_READY_TIMEOUT_MS
        val deadlineMs = startedAtMs + timeoutMs

        while (System.currentTimeMillis() < deadlineMs) {
            if (project.isDisposed || !isWidgetAlive(widget)) {
                return false
            }
            if (isCliReadyForInput(widget, isAgy, startedAtMs)) {
                sleepQuietly(READY_SETTLE_DELAY_MS)
                return !project.isDisposed && isWidgetAlive(widget)
            }
            sleepQuietly(READY_POLL_INTERVAL_MS)
        }
        return !project.isDisposed && isWidgetAlive(widget)
    }

    /**
     * 判断当前终端内的 CLI 是否已进入可接收输入的交互状态。
     */
    private fun isCliReadyForInput(widget: ShellTerminalWidget, isAgy: Boolean, startedAtMs: Long): Boolean {
        if (isAgy) {
            val screenLines = AgyMetricsService.readTerminalScreenLines(widget)
            return screenLines != null && AgyMetricsService.isAtMainPrompt(screenLines)
        }
        val elapsedMs = System.currentTimeMillis() - startedAtMs
        return elapsedMs >= CUSTOM_CLI_MIN_WAIT_MS && isBracketedPasteEnabled(widget)
    }

    /**
     * 判断目标终端控件是否仍保持活跃的 TTY 连接。
     */
    private fun isWidgetAlive(widget: ShellTerminalWidget): Boolean {
        val connector = widget.ttyConnector
        return connector == null || connector.isConnected
    }

    /**
     * 静默休眠指定毫秒，响应线程中断。
     */
    private fun sleepQuietly(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /**
     * 将文本写入终端输入框；若启用 autoSubmit，则在粘贴完成后短延迟发送回车提交，避免与粘贴结束控制序列粘包。
     */
    private fun deliverPayload(widget: ShellTerminalWidget, text: String, autoSubmit: Boolean) {
        writeTextAsPaste(widget, text)
        if (!autoSubmit) return
        AppExecutorUtil.getAppScheduledExecutorService().schedule(
            {
                if (!project.isDisposed && isWidgetAlive(widget)) {
                    writeRawToTty(widget, "\r")
                }
            },
            AUTO_SUBMIT_DELAY_MS,
            TimeUnit.MILLISECONDS
        )
    }

    /**
     * 查找当前已打开的目标 Antigravity 终端控件，不激活工具窗口也不新建终端。
     */
    fun findAgyTerminalWidget(): ShellTerminalWidget? {
        val settings = AgySettingsState.getInstance()
        val manager = TerminalToolWindowManager.getInstance(project)
        val existingContent = findAgyContent(manager, settings.terminalTabTitle) ?: return null
        return TerminalToolWindowManager.getWidgetByContent(existingContent) as? ShellTerminalWidget
    }

    /**
     * 向当前活跃的 Antigravity 终端静默发送 `/context\r` 命令以刷新上下文统计。
     */
    fun sendContextCommand(): Boolean = sendRawToActiveTerminal("/context\r")

    /**
     * 向当前活跃的 Antigravity 终端发送 `/compact\r` 命令以触发上下文压缩。
     */
    fun sendCompactCommand(): Boolean = sendRawToActiveTerminal("/compact\r")

    /**
     * 向当前活跃的 Antigravity 终端发送 ESC 控制符以关闭上下文弹窗面板。
     */
    fun sendEscapeCommand(): Boolean = sendRawToActiveTerminal("\u001B")

    /**
     * 在不激活或新建终端标签页的前提下，向已存在的目标终端发送原始控制序列或指令。
     */
    private fun sendRawToActiveTerminal(rawText: String): Boolean {
        val widget = findAgyTerminalWidget() ?: return false
        writeRawToTty(widget, rawText)
        return true
    }

    /**
     * 按标签页标题或已追踪的控件引用查找匹配的终端 Content，兼容 CLI 运行期间动态修改标签页标题的情况。
     */
    private fun findAgyContent(manager: TerminalToolWindowManager, targetTitle: String): Content? {
        val contentManager = manager.toolWindow?.contentManager ?: return null
        val contents = contentManager.contents
        val exactMatch = contents.firstOrNull { it.displayName.equals(targetTitle, ignoreCase = true) }
        if (exactMatch != null) {
            val widget = TerminalToolWindowManager.getWidgetByContent(exactMatch) as? ShellTerminalWidget
            if (widget != null) {
                trackedWidgetRef = WeakReference(widget)
            }
            return exactMatch
        }

        val tracked = trackedWidgetRef?.get()
        if (tracked != null) {
            val byWidget = contents.firstOrNull { TerminalToolWindowManager.getWidgetByContent(it) === tracked }
            if (byWidget != null) {
                return byWidget
            }
        }

        return contents.firstOrNull { it.displayName.contains(targetTitle, ignoreCase = true) }
    }

    /**
     * 拼装完整的 CLI 启动命令；仅在目标命令为 `agy`、开启状态栏监控且未手动指定 `--settings` 时
     * 附加会话级 statusLine 配置，避免自定义为 `codex` / `claude` 等 CLI 时因未知参数报错。
     */
    private fun buildLaunchCommand(
        settings: AgySettingsState,
        metricsService: AgyMetricsService,
        isAgy: Boolean
    ): String {
        val cmd = settings.commandPath.trim().ifEmpty { "agy" }
        val args = settings.defaultArgs.trim()
        val baseCmd = if (args.isEmpty()) cmd else "$cmd $args"
        if (!isAgy || !settings.showStatusBarMetrics || args.contains("--settings")) {
            return baseCmd
        }
        val sessionSettingsPath = metricsService.prepareSessionSettingsFile() ?: return baseCmd
        val escapedPath = sessionSettingsPath.replace("\"", "\\\"")
        return "$baseCmd --settings \"$escapedPath\""
    }

    /**
     * 判断配置的可执行路径是否为 Antigravity CLI（`agy`），兼容绝对路径与 Windows 扩展名。
     */
    private fun isAgyExecutable(commandPath: String): Boolean {
        val trimmed = commandPath.trim()
        if (trimmed.isEmpty()) return true
        val token = extractFirstCommandToken(trimmed)
        val fileName = token.substringAfterLast('/').substringAfterLast('\\')
        val baseName = fileName.replace(WINDOWS_SCRIPT_EXT_REGEX, "")
        return baseName.equals("agy", ignoreCase = true)
    }

    /**
     * 提取命令路径字符串中的主可执行文件片段（支持带引号的含空格路径）。
     */
    private fun extractFirstCommandToken(command: String): String {
        if (command.startsWith("\"")) {
            val closing = command.indexOf('"', startIndex = 1)
            if (closing > 1) return command.substring(1, closing)
        }
        if (command.startsWith("'")) {
            val closing = command.indexOf('\'', startIndex = 1)
            if (closing > 1) return command.substring(1, closing)
        }
        return command.substringBefore(' ').trim('"', '\'')
    }

    /**
     * 向终端写入待插入输入框的文本；若终端已启用 Bracketed Paste 模式，则使用粘贴转义序列包裹，
     * 避免长路径被当成高频逐字按键输入导致终端局部重绘抖动。
     */
    private fun writeTextAsPaste(widget: ShellTerminalWidget, text: String) {
        val payload = if (isBracketedPasteEnabled(widget)) {
            val sanitized = text.replace(BRACKETED_PASTE_END, "")
            "$BRACKETED_PASTE_START$sanitized$BRACKETED_PASTE_END"
        } else {
            text
        }
        writeRawToTty(widget, payload)
    }

    /**
     * 检测目标终端当前是否处于 Bracketed Paste 模式，避免在普通 Shell 或启动过渡期误发控制序列。
     */
    private fun isBracketedPasteEnabled(widget: ShellTerminalWidget): Boolean {
        val terminal = widget.terminal
        return terminal is JediTerminal && terminal.isModelEnabled(TerminalMode.BracketedPasteMode)
    }

    /**
     * 将原始文本写入终端 TTY 连接。
     */
    private fun writeRawToTty(widget: ShellTerminalWidget, text: String) {
        try {
            val connector = widget.ttyConnector
            if (connector != null && connector.isConnected) {
                connector.write(text)
            } else {
                widget.terminalStarter?.sendString(text, false)
            }
        } catch (e: Exception) {
            logger.warn("Failed to write text to terminal TTY", e)
        }
    }

    companion object {
        /** 终端 Bracketed Paste 起始控制序列 */
        private const val BRACKETED_PASTE_START = "\u001B[200~"

        /** 终端 Bracketed Paste 结束控制序列 */
        private const val BRACKETED_PASTE_END = "\u001B[201~"

        /** 自动拉起 CLI 时检测主提示符就绪的轮询间隔（毫秒） */
        private const val READY_POLL_INTERVAL_MS = 150L

        /** 自动拉起 CLI 后检测到主提示符的稳定缓冲时长（毫秒） */
        private const val READY_SETTLE_DELAY_MS = 150L

        /** 自动拉起 `agy` 的最长就绪等待时间（毫秒），超时后兜底写入 */
        private const val READY_TIMEOUT_MS = 8000L

        /** 自动拉起其他自定义 CLI（如 `claude`/`codex`）前跳过 Shell 过渡期的最小等待时间（毫秒） */
        private const val CUSTOM_CLI_MIN_WAIT_MS = 600L

        /** 自动拉起其他自定义 CLI 的最长兜底等待时间（毫秒） */
        private const val CUSTOM_CLI_READY_TIMEOUT_MS = 3500L

        /** 粘贴文本与自动回车提交之间的间隔时长（毫秒），避免控制序列粘包 */
        private const val AUTO_SUBMIT_DELAY_MS = 80L

        /** 匹配 Windows 常见可执行文件或脚本扩展名 */
        private val WINDOWS_SCRIPT_EXT_REGEX = Regex("\\.(exe|cmd|bat|ps1)$", RegexOption.IGNORE_CASE)

        /**
         * 获取项目级的终端管理服务实例。
         */
        fun getInstance(project: Project): AgyTerminalService =
            project.getService(AgyTerminalService::class.java)
    }
}
