package com.github.agylauncher.intentions

import com.github.agylauncher.AgyBundle
import com.github.agylauncher.actions.AgyDiagnosticCollector
import com.github.agylauncher.settings.AgySettingsState
import com.github.agylauncher.terminal.AgyTerminalService
import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInsight.intention.LowPriorityAction
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile

/**
 * 编辑器报错/警告波浪线上的 Alt+Enter（Option+Enter）快速修复入口。
 * 将光标所在行（或选区）的文件引用与诊断信息组装为修复指令，直接发送到 Antigravity 终端并自动提交。
 */
class FixDiagnosticWithAgyIntention : IntentionAction, LowPriorityAction, DumbAware {

    /**
     * 返回 Alt+Enter 弹出菜单中展示的动作名称。
     */
    override fun getText(): String = AgyBundle.message("intention.AgyLauncher.FixDiagnostic.text")

    /**
     * 返回意图设置面板中的分组名称。
     */
    override fun getFamilyName(): String = AgyBundle.message("intention.AgyLauncher.FixDiagnostic.familyName")

    /**
     * 仅在当前光标行或选区存在错误或警告级别诊断时展示该快速修复项。
     */
    override fun isAvailable(project: Project, editor: Editor?, file: PsiFile?): Boolean {
        if (editor == null || file?.virtualFile == null) {
            return false
        }
        return AgyDiagnosticCollector.hasDiagnosticsAtCaretOrSelection(project, editor)
    }

    /**
     * 提取诊断信息并构造修复提示词，聚焦 Antigravity 终端后写入并自动回车提交。
     */
    override fun invoke(project: Project, editor: Editor?, file: PsiFile?) {
        val activeEditor = editor ?: return
        val virtualFile = file?.virtualFile ?: return
        val settings = AgySettingsState.getInstance()
        val refWithDiagnostic = AgyDiagnosticCollector.formatEditorRangesDiagnostics(
            project,
            activeEditor,
            virtualFile,
            settings
        )
        if (refWithDiagnostic.isEmpty()) return

        val payload = AgyBundle.message("intention.AgyLauncher.FixDiagnostic.prompt", refWithDiagnostic)
        AgyTerminalService.getInstance(project).sendTextToAgy(
            text = payload,
            focusTerminal = true,
            autoSubmit = true
        )
    }

    /**
     * 该操作仅向内置终端发送指令而不直接修改文档，无需包裹在 WriteAction 中。
     */
    override fun startInWriteAction(): Boolean = false

    /**
     * 禁用 Intention 悬停预览执行，避免光标停留预览时误向终端发送指令。
     */
    override fun generatePreview(project: Project, editor: Editor, file: PsiFile): IntentionPreviewInfo =
        IntentionPreviewInfo.EMPTY
}
