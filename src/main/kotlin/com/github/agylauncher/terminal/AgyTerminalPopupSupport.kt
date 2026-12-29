package com.github.agylauncher.terminal

import com.github.agylauncher.AgyBundle
import com.github.agylauncher.actions.SendConsoleLogToAgyAction
import com.intellij.execution.actions.ConsoleActionsPostProcessor
import com.intellij.execution.ui.ConsoleView
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.terminal.JBTerminalSystemSettingsProviderBase
import com.intellij.terminal.JBTerminalWidget
import com.intellij.terminal.TerminalExecutionConsole
import com.intellij.ui.content.ContentManager
import com.intellij.ui.content.ContentManagerEvent
import com.intellij.ui.content.ContentManagerListener
import com.intellij.util.ui.UIUtil
import com.jediterm.terminal.ui.TerminalAction
import com.jediterm.terminal.ui.TerminalActionPresentation
import com.jediterm.terminal.ui.TerminalActionProvider
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import javax.swing.JComponent

/**
 * 为基于 JediTerm 的终端控件（包括 Run/Debug 中的 Vite/npm PTY 控制台与内置经典终端标签页）
 * 注入「发送选中日志到 Antigravity」右键菜单项的注册工具。
 */
object AgyTerminalPopupRegistrar {

    /** 防止循环引用导致死循环的最大动作提供器链长度 */
    private const val MAX_PROVIDER_CHAIN_DEPTH = 32

    /**
     * 幂等地将「发送选中日志到 Antigravity」动作提供器追加到指定 JBTerminalWidget 的菜单链末尾。
     */
    fun attachToWidget(project: Project, widget: JBTerminalWidget) {
        if (project.isDisposed) return
        var current: TerminalActionProvider = widget
        var depth = 0
        while (depth < MAX_PROVIDER_CHAIN_DEPTH) {
            if (current is AgySendLogTerminalActionProvider) {
                return
            }
            val next = current.nextProvider
            if (next == null) {
                current.setNextProvider(AgySendLogTerminalActionProvider(project, widget))
                return
            }
            current = next
            depth++
        }
    }

    /**
     * 递归扫描指定 Swing 组件子树内的全部 JBTerminalWidget，并统一挂载发送日志右键菜单项。
     */
    fun attachToHierarchy(project: Project, root: JComponent?) {
        if (project.isDisposed || root == null) return
        val widgets = UIUtil.findComponentsOfType(root, JBTerminalWidget::class.java)
        widgets.forEach { widget ->
            attachToWidget(project, widget)
        }
    }
}

/**
 * 挂接在 JediTerm 右键菜单提供器链上的动作提供器。
 * 在经典终端与 PTY 运行控制台（如 npm/Vite Run 窗口）右键菜单中提供「发送选中日志到 Antigravity」。
 */
private class AgySendLogTerminalActionProvider(
    private val project: Project,
    widget: JBTerminalWidget
) : TerminalActionProvider {

    private val widgetRef = WeakReference(widget)
    private var nextProviderRef: TerminalActionProvider? = null

    /**
     * 返回右键菜单条目，选中文本为空时自动置灰，快捷键提示与 IDE Keymap 保持同步。
     */
    override fun getActions(): List<TerminalAction> {
        val label = AgyBundle.message("action.AgyLauncher.SendConsoleLog.text")
        val keyStrokes = JBTerminalSystemSettingsProviderBase.getKeyStrokesByActionId(
            SendConsoleLogToAgyAction.ACTION_ID
        )
        val presentation = TerminalActionPresentation(label, keyStrokes)
        val action = TerminalAction(presentation) {
            val widget = widgetRef.get()
            val selectedText = widget?.selectedText
            if (selectedText.isNullOrBlank() || project.isDisposed) {
                return@TerminalAction false
            }
            val sourceLabel = SendConsoleLogToAgyAction.resolveSourceLabel(project, widget)
            SendConsoleLogToAgyAction.sendRawLog(project, selectedText, sourceLabel)
            true
        }
            .withEnabledSupplier { !widgetRef.get()?.selectedText.isNullOrBlank() }
            .separatorBefore(true)
        return listOf(action)
    }

    /**
     * 返回责任链中的下一个终端动作提供器。
     */
    override fun getNextProvider(): TerminalActionProvider? = nextProviderRef

    /**
     * 设置责任链中的下一个终端动作提供器。
     */
    override fun setNextProvider(provider: TerminalActionProvider?) {
        nextProviderRef = provider
    }
}

/**
 * 拦截所有新建的 PTY 控制台（TerminalExecutionConsole，如 npm/Vite/Node 运行输出），
 * 在控制台初始化时立即为其内置的 JBTerminalWidget 注入「发送选中日志到 Antigravity」右键菜单项。
 */
class AgyConsoleActionsPostProcessor : ConsoleActionsPostProcessor() {

    /**
     * 在控制台动作初始化阶段识别 TerminalExecutionConsole 并注入右键菜单扩展，不改动原有工具栏按钮。
     */
    override fun postProcess(console: ConsoleView, actions: Array<AnAction>): Array<AnAction> {
        if (console is TerminalExecutionConsole) {
            val widget = console.terminalWidget
            AgyTerminalPopupRegistrar.attachToWidget(widget.project, widget)
        }
        return actions
    }
}

/**
 * 项目启动后自动监听 Run、Debug、Services、Build 与 Terminal 等工具窗口，
 * 覆盖所有经典终端标签页及插件安装前已打开的控制台标签页，确保右键菜单项全场景可用。
 */
class AgyTerminalPopupStartupActivity : ProjectActivity {

    private val observedManagers = Collections.newSetFromMap(WeakHashMap<ContentManager, Boolean>())

    /**
     * 扫描当前已注册工具窗口并订阅后续工具窗口注册与展示事件。
     */
    override suspend fun execute(project: Project) {
        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed) return@invokeLater
            val manager = ToolWindowManager.getInstance(project)
            manager.toolWindowIds.forEach { id ->
                manager.getToolWindow(id)?.let { attachToToolWindow(project, it) }
            }
            subscribeToolWindowEvents(project)
        }
    }

    /**
     * 订阅工具窗口注册与激活事件，以便延迟创建的控制台或终端工具窗口也能及时注入菜单。
     */
    private fun subscribeToolWindowEvents(project: Project) {
        project.messageBus.connect(project).subscribe(
            ToolWindowManagerListener.TOPIC,
            object : ToolWindowManagerListener {
                override fun toolWindowsRegistered(ids: List<String>, toolWindowManager: ToolWindowManager) {
                    ids.forEach { id ->
                        toolWindowManager.getToolWindow(id)?.let { attachToToolWindow(project, it) }
                    }
                }

                override fun toolWindowShown(toolWindow: ToolWindow) {
                    attachToToolWindow(project, toolWindow)
                }
            }
        )
    }

    /**
     * 为已初始化内容的工具窗口绑定内容监听，并立即扫描其组件树中已有的 JBTerminalWidget。
     */
    private fun attachToToolWindow(project: Project, toolWindow: ToolWindow) {
        if (project.isDisposed) return
        val contentManager = toolWindow.contentManagerIfCreated ?: return
        AgyTerminalPopupRegistrar.attachToHierarchy(project, toolWindow.component)

        if (!observedManagers.add(contentManager)) return
        contentManager.addContentManagerListener(object : ContentManagerListener {
            override fun contentAdded(event: ContentManagerEvent) {
                scheduleHierarchyScan(project, event.content.component)
            }

            override fun selectionChanged(event: ContentManagerEvent) {
                if (event.operation == ContentManagerEvent.ContentOperation.add) {
                    scheduleHierarchyScan(project, event.content.component)
                }
            }
        })
    }

    /**
     * 在下一轮 EDT 周期扫描新添加或切换到的标签页组件树，等待嵌套的 RunnerLayoutUi 挂载完成。
     */
    private fun scheduleHierarchyScan(project: Project, component: JComponent?) {
        ApplicationManager.getApplication().invokeLater {
            if (!project.isDisposed) {
                AgyTerminalPopupRegistrar.attachToHierarchy(project, component)
            }
        }
    }
}
