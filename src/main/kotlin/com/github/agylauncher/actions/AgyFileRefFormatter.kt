package com.github.agylauncher.actions

import com.github.agylauncher.settings.AgySettingsState
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import java.io.File

/**
 * 编辑器目标行区间及对应文档偏移范围。
 */
data class EditorLineRange(
    /** 1-based 起始行号 */
    val startLine: Int,
    /** 1-based 结束行号 */
    val endLine: Int,
    /** 起始行的行首偏移量 */
    val startOffset: Int,
    /** 结束行的行尾偏移量 */
    val endOffset: Int,
    /** 格式化后的冒号行号后缀（如 `:12` 或 `:10-25`） */
    val lineSuffix: String
)

/**
 * Antigravity 文件引用格式化工具。
 * 统一处理项目相对路径解析、含空格路径引号包裹、@ 前缀、编辑器行号提取及末尾空格拼接。
 */
object AgyFileRefFormatter {

    /**
     * 根据设置将虚拟文件格式化为带可选前缀与行号后缀的引用字符串。
     */
    fun formatReference(
        project: Project,
        file: VirtualFile,
        settings: AgySettingsState,
        lineSuffix: String = ""
    ): String {
        var pathStr = resolvePath(project, file, settings.useRelativePath)
        if (pathStr.contains(" ")) {
            pathStr = "\"$pathStr\""
        }
        val prefix = if (settings.useAtPrefix) "@" else ""
        return "$prefix$pathStr$lineSuffix"
    }

    /**
     * 将 1-based 起止行号格式化为终端可直接点击跳转的冒号行号后缀（如 `:12` 或 `:10-25`）。
     */
    fun formatLineSuffix(startLine: Int, endLine: Int): String {
        return if (startLine == endLine) {
            ":$startLine"
        } else {
            ":$startLine-$endLine"
        }
    }

    /**
     * 解析编辑器当前所有选区（支持多光标多选区）对应的行号区间列表，按行号升序排列并合并重叠区间；
     * 无任何选区时返回空列表。
     */
    fun resolveSelectionLineRanges(editor: Editor): List<EditorLineRange> {
        val document = editor.document
        val rawRanges = editor.caretModel.allCarets
            .filter { it.hasSelection() }
            .map { caret ->
                resolveZeroBasedLineBounds(document, caret.selectionStart, caret.selectionEnd)
            }
        return mergeAndBuildLineRanges(document, rawRanges)
    }

    /**
     * 解析编辑器当前目标行区间列表（支持多光标）：
     * 若存在至少一个选区，返回所有选区合并排序后的区间；否则返回全部光标所在行（去重排序）。
     */
    fun resolveEditorLineRanges(editor: Editor): List<EditorLineRange> {
        val selectionRanges = resolveSelectionLineRanges(editor)
        if (selectionRanges.isNotEmpty()) {
            return selectionRanges
        }
        val document = editor.document
        val caretBounds = editor.caretModel.allCarets
            .map { caret ->
                val line = document.getLineNumber(caret.offset)
                line to line
            }
        return mergeAndBuildLineRanges(document, caretBounds)
    }

    /**
     * 解析编辑器当前主选区（无选区时退化为主光标所在行）的行号区间，供单区间场景复用。
     */
    fun resolveEditorLineRange(editor: Editor): EditorLineRange {
        val document = editor.document
        val selectionModel = editor.selectionModel
        val bounds = if (selectionModel.hasSelection()) {
            resolveZeroBasedLineBounds(document, selectionModel.selectionStart, selectionModel.selectionEnd)
        } else {
            val caretLine = document.getLineNumber(editor.caretModel.offset)
            caretLine to caretLine
        }
        return buildLineRange(document, bounds.first, bounds.second)
    }

    /**
     * 根据单个选区的起止偏移计算 0-based 起止行号；若选区恰好结束于下一行行首则不计入该空行。
     */
    private fun resolveZeroBasedLineBounds(document: Document, startOffset: Int, endOffset: Int): Pair<Int, Int> {
        val startLine = document.getLineNumber(startOffset)
        val rawEndLine = document.getLineNumber(endOffset)
        val endLine = if (rawEndLine > startLine && endOffset == document.getLineStartOffset(rawEndLine)) {
            rawEndLine - 1
        } else {
            rawEndLine
        }
        return startLine to endLine
    }

    /**
     * 将多组 0-based 行区间按起始行排序并合并重叠区间，转换为完整的 EditorLineRange 列表。
     */
    private fun mergeAndBuildLineRanges(
        document: Document,
        rawBounds: List<Pair<Int, Int>>
    ): List<EditorLineRange> {
        if (rawBounds.isEmpty()) return emptyList()
        val sorted = rawBounds.sortedWith(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
        val merged = mutableListOf<Pair<Int, Int>>()
        for (range in sorted) {
            if (merged.isEmpty()) {
                merged.add(range)
                continue
            }
            val last = merged.last()
            if (range.first <= last.second) {
                merged[merged.lastIndex] = last.first to maxOf(last.second, range.second)
            } else {
                merged.add(range)
            }
        }
        return merged.map { (startZero, endZero) -> buildLineRange(document, startZero, endZero) }
    }

    /**
     * 根据 0-based 起止行号构造对应的 EditorLineRange 对象。
     */
    private fun buildLineRange(document: Document, startLineZeroBased: Int, endLineZeroBased: Int): EditorLineRange {
        val startOffset = document.getLineStartOffset(startLineZeroBased)
        val endOffset = document.getLineEndOffset(endLineZeroBased)
        val startLine = startLineZeroBased + 1
        val endLine = endLineZeroBased + 1
        return EditorLineRange(
            startLine = startLine,
            endLine = endLine,
            startOffset = startOffset,
            endOffset = endOffset,
            lineSuffix = formatLineSuffix(startLine, endLine)
        )
    }

    /**
     * 按配置决定是否在发送文本末尾追加空格。
     */
    fun applyTrailingSpace(text: String, settings: AgySettingsState): String =
        if (settings.appendTrailingSpace) "$text " else text

    /**
     * 解析目标文件的路径字符串，支持返回相对项目根目录的路径或绝对路径。
     */
    fun resolvePath(project: Project, file: VirtualFile, useRelative: Boolean): String {
        if (!useRelative) {
            return file.path
        }
        val basePath = project.basePath ?: return file.path
        val baseDir = File(basePath)
        val targetFile = File(file.path)
        return try {
            val projectDir = project.guessProjectDir()
            val relative = if (projectDir != null) {
                VfsUtilCore.getRelativePath(file, projectDir)
            } else {
                null
            } ?: targetFile.relativeTo(baseDir).path
            relative.replace('\\', '/')
        } catch (_: Exception) {
            file.path
        }
    }
}
