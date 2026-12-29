package com.github.agylauncher.actions

import com.github.agylauncher.AgyBundle
import com.github.agylauncher.settings.AgySettingsState
import com.github.agylauncher.terminal.AgyTerminalService
import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.project.DumbAware

/**
 * 提取当前编辑器光标所在行（或选区范围）的报错/警告诊断信息，
 * 并连同文件路径与行号一并发送到 Antigravity CLI 终端的动作。
 */
class SendDiagnosticToAgyAction : AnAction(), DumbAware {

    /**
     * 指定动作状态更新在后台线程执行。
     */
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    /**
     * 更新动作可见性与可用性，仅在打开项目且焦点位于编辑器内时显示并启用。
     */
    override fun update(e: AnActionEvent) {
        val project = e.project
        val editor = e.getData(CommonDataKeys.EDITOR)
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
        e.presentation.isEnabledAndVisible = project != null && editor != null && file != null
    }

    /**
     * 提取当前行诊断信息，拼接文件位置后发送到 Antigravity 终端；若无诊断则弹出轻量提示。
     */
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE) ?: return

        val settings = AgySettingsState.getInstance()
        val formatted = AgyDiagnosticCollector.formatEditorRangesDiagnostics(project, editor, file, settings)
        if (formatted.isEmpty()) {
            HintManager.getInstance().showInformationHint(
                editor,
                AgyBundle.message("action.AgyLauncher.SendDiagnostic.noDiagnostic")
            )
            return
        }

        val payload = AgyFileRefFormatter.applyTrailingSpace(formatted, settings)

        AgyTerminalService.getInstance(project).sendTextToAgy(payload)
    }
}
