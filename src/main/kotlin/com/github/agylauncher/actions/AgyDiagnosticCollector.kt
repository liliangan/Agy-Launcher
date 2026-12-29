package com.github.agylauncher.actions

import com.github.agylauncher.AgyBundle
import com.github.agylauncher.settings.AgySettingsState
import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.impl.DocumentMarkupModel
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Computable
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VirtualFile

/**
 * 单条编辑器诊断条目模型。
 */
data class FileDiagnosticEntry(
    /** 1-based 诊断所在行号 */
    val line: Int,
    /** 诊断严重级别 */
    val severity: HighlightSeverity,
    /** 归一化后的纯文本诊断信息 */
    val message: String
)

/**
 * 编辑器诊断信息提取与格式化工具。
 * 供单行诊断发送、整文件错误发送与 Alt+Enter 快速修复共同复用。
 */
object AgyDiagnosticCollector {

    /** 整文件批量发送时的最大诊断条数，避免超长生成文件刷屏终端 */
    private const val MAX_FILE_DIAGNOSTICS = 50

    /**
     * 快速判断编辑器当前光标行或全部选区范围内是否存在错误或警告级别诊断。
     */
    fun hasDiagnosticsAtCaretOrSelection(project: Project, editor: Editor): Boolean {
        val ranges = AgyFileRefFormatter.resolveEditorLineRanges(editor)
        return ranges.any { range ->
            collectDiagnosticsInRange(project, editor.document, range.startOffset, range.endOffset).isNotEmpty()
        }
    }

    /**
     * 收集编辑器全部目标区间（支持多光标多选区）的诊断并格式化输出；无诊断时返回空字符串。
     */
    fun formatEditorRangesDiagnostics(
        project: Project,
        editor: Editor,
        file: VirtualFile,
        settings: AgySettingsState
    ): String {
        val ranges = AgyFileRefFormatter.resolveEditorLineRanges(editor)
        val parts = ranges.mapNotNull { range ->
            val diagnostics = collectDiagnosticsInRange(
                project,
                editor.document,
                range.startOffset,
                range.endOffset
            )
            if (diagnostics.isEmpty()) {
                null
            } else {
                formatSingleRangeDiagnostic(project, file, range.lineSuffix, diagnostics, settings)
            }
        }
        return parts.joinToString("\n")
    }

    /**
     * 提取文档指定偏移范围内的错误/警告去重描述；范围内同时存在错误与警告时优先返回错误级别诊断。
     */
    fun collectDiagnosticsInRange(
        project: Project,
        document: Document,
        rangeStart: Int,
        rangeEnd: Int
    ): List<String> {
        return ApplicationManager.getApplication().runReadAction(Computable {
            val matched = findHighlights(project, document) { info ->
                info.endOffset >= rangeStart && info.startOffset <= rangeEnd
            }
            if (matched.isEmpty()) {
                return@Computable emptyList()
            }
            prioritizeErrors(matched)
                .mapNotNull { extractMessage(it) }
                .distinct()
        })
    }

    /**
     * 提取整个文档的全部错误级别诊断（按行号升序去重）；若全文件无错误则回退提取警告级别诊断。
     */
    fun collectAllFileDiagnostics(project: Project, document: Document): List<FileDiagnosticEntry> {
        return ApplicationManager.getApplication().runReadAction(Computable {
            val matched = findHighlights(project, document) { true }
            if (matched.isEmpty()) {
                return@Computable emptyList()
            }
            val docLength = document.textLength
            prioritizeErrors(matched)
                .mapNotNull { info ->
                    val message = extractMessage(info) ?: return@mapNotNull null
                    val safeOffset = info.startOffset.coerceIn(0, docLength)
                    val line = document.getLineNumber(safeOffset) + 1
                    FileDiagnosticEntry(line, info.severity, message)
                }
                .distinctBy { it.line to it.message }
                .sortedBy { it.line }
        })
    }

    /**
     * 将单行/选区诊断列表格式化为终端引用文本（如 `src/api/user.ts:42 [TS2322: ...]`）。
     */
    fun formatSingleRangeDiagnostic(
        project: Project,
        file: VirtualFile,
        lineSuffix: String,
        diagnostics: List<String>,
        settings: AgySettingsState
    ): String {
        val baseRef = AgyFileRefFormatter.formatReference(project, file, settings, lineSuffix)
        val diagnosticText = diagnostics.joinToString("; ")
        return "$baseRef [$diagnosticText]"
    }

    /**
     * 将整文件多条诊断格式化为按行排列的引用列表；超出上限时附加截断说明。
     */
    fun formatAllFileDiagnostics(
        project: Project,
        file: VirtualFile,
        entries: List<FileDiagnosticEntry>,
        settings: AgySettingsState
    ): String {
        val limited = entries.take(MAX_FILE_DIAGNOSTICS)
        val lines = limited.map { entry ->
            val lineSuffix = AgyFileRefFormatter.formatLineSuffix(entry.line, entry.line)
            val ref = AgyFileRefFormatter.formatReference(project, file, settings, lineSuffix)
            "$ref [${entry.message}]"
        }.toMutableList()

        if (entries.size > MAX_FILE_DIAGNOSTICS) {
            lines.add(
                AgyBundle.message(
                    "action.AgyLauncher.SendAllFileDiagnostics.truncated",
                    entries.size - MAX_FILE_DIAGNOSTICS
                )
            )
        }
        return lines.joinToString("\n")
    }

    /**
     * 从文档 MarkupModel 中查询满足条件的警告及以上级别 HighlightInfo。
     */
    private fun findHighlights(
        project: Project,
        document: Document,
        predicate: (HighlightInfo) -> Boolean
    ): List<HighlightInfo> {
        val markupModel = DocumentMarkupModel.forDocument(document, project, false)
            ?: return emptyList()
        return markupModel.allHighlighters
            .asSequence()
            .filter { it.isValid }
            .mapNotNull { HighlightInfo.fromRangeHighlighter(it) }
            .filter { it.severity >= HighlightSeverity.WARNING && predicate(it) }
            .sortedBy { it.startOffset }
            .toList()
    }

    /**
     * 存在 ERROR 级别诊断时仅保留 ERROR，避免噪音警告淹没核心报错。
     */
    private fun prioritizeErrors(highlights: List<HighlightInfo>): List<HighlightInfo> {
        val errors = highlights.filter { it.severity >= HighlightSeverity.ERROR }
        return errors.ifEmpty { highlights }
    }

    /**
     * 提取单个 HighlightInfo 的纯文本描述；若 description 为空则回退解析去标签后的 toolTip。
     */
    private fun extractMessage(info: HighlightInfo): String? {
        val raw = info.description?.takeIf { it.isNotBlank() }
            ?: info.toolTip?.let { StringUtil.removeHtmlTags(it, true) }
            ?: return null

        val normalized = raw.replace(Regex("\\s+"), " ").trim()
        return normalized.ifEmpty { null }
    }
}
