package com.github.agylauncher.actions

import com.github.agylauncher.settings.AgySettingsState
import com.github.agylauncher.terminal.AgyTerminalService
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile

/**
 * 弹出轻量 Quick Ask 浮窗，自动携带当前文件/选区行号引用，
 * 输入问题或点选快捷预设后直接发送到 Antigravity CLI 终端并自动回车提交的动作。
 */
class AskAgyAction : AnAction(), DumbAware {

    /**
     * 指定动作状态更新在后台线程执行。
     */
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    /**
     * 更新动作可见性与可用性，打开任意项目时均可随时呼出 Quick Ask。
     */
    override fun update(e: AnActionEvent) {
        e.presentation.isVisible = true
        e.presentation.isEnabled = e.project != null
    }

    /**
     * 收集当前文件与选区上下文并打开 Quick Ask 浮窗，提交后聚焦终端并自动发送执行。
     */
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR)
        val files = getSelectedFiles(e)
        val context = buildAskContext(project, editor, files)

        AskAgyPopup.show(project, editor, context) { payload ->
            AgyTerminalService.getInstance(project).sendTextToAgy(
                text = payload,
                focusTerminal = true,
                autoSubmit = true
            )
        }
    }

    /**
     * 根据当前编辑器选区或项目视图选中文件，构建 Quick Ask 的附带引用及可选报错诊断引用。
     */
    private fun buildAskContext(
        project: Project,
        editor: Editor?,
        files: List<VirtualFile>
    ): AskAgyContext {
        if (files.isEmpty()) {
            return AskAgyContext(referenceText = "")
        }

        val settings = AgySettingsState.getInstance()
        val formattedRefs = if (files.size == 1 && editor != null && settings.includeLineNumbers) {
            val selectionRanges = AgyFileRefFormatter.resolveSelectionLineRanges(editor)
            if (selectionRanges.isNotEmpty()) {
                selectionRanges.map { range ->
                    AgyFileRefFormatter.formatReference(project, files.first(), settings, range.lineSuffix)
                }
            } else {
                listOf(AgyFileRefFormatter.formatReference(project, files.first(), settings))
            }
        } else {
            files.map { file -> AgyFileRefFormatter.formatReference(project, file, settings) }
        }

        val diagnosticRef = resolveEditorDiagnosticRef(project, editor, files, settings)
        return AskAgyContext(
            referenceText = formattedRefs.joinToString(" "),
            diagnosticRefText = diagnosticRef
        )
    }

    /**
     * 若当前处于单文件编辑器内且光标行或全部选区存在诊断信息，额外构建带诊断详情的引用供“修复”预设使用。
     */
    private fun resolveEditorDiagnosticRef(
        project: Project,
        editor: Editor?,
        files: List<VirtualFile>,
        settings: AgySettingsState
    ): String? {
        if (editor == null || files.size != 1) {
            return null
        }
        val file = files.first()
        val parts = AgyDiagnosticCollector.formatEditorRangesDiagnostics(project, editor, file, settings)
        return parts.ifEmpty { null }
    }

    /**
     * 从动作上下文中提取当前选中的单文件或多文件列表。
     */
    private fun getSelectedFiles(e: AnActionEvent): List<VirtualFile> {
        val multiFiles = e.getData(CommonDataKeys.VIRTUAL_FILE_ARRAY)
        if (!multiFiles.isNullOrEmpty()) {
            return multiFiles.toList()
        }
        val singleFile = e.getData(CommonDataKeys.VIRTUAL_FILE)
        return if (singleFile != null) listOf(singleFile) else emptyList()
    }
}
