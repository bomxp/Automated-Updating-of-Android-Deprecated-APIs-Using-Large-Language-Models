package com.guppy.applier

import com.guppy.model.PatchResult
import com.guppy.model.PipelineResult
import java.io.File

data class ApplyResult(
    val filePath: String,
    val applied: Boolean,
    val backupPath: String? = null,
    val errorMessage: String = ""
)

class PatchApplier(
    private val createBackup: Boolean = true
) {

    fun apply(pipelineResult: PipelineResult): ApplyResult {
        val patch = pipelineResult.patch ?: return ApplyResult(
            filePath = pipelineResult.usage.filePath,
            applied = false,
            errorMessage = "No patch available"
        )

        if (!pipelineResult.success) {
            return ApplyResult(
                filePath = pipelineResult.usage.filePath,
                applied = false,
                errorMessage = "Pipeline result indicates failure: ${pipelineResult.failureReason}"
            )
        }

        return applyPatch(pipelineResult.usage.filePath, patch)
    }

    fun applyPatch(filePath: String, patch: PatchResult): ApplyResult {
        val file = File(filePath)
        if (!file.exists()) {
            return ApplyResult(
                filePath = filePath,
                applied = false,
                errorMessage = "Source file not found: $filePath"
            )
        }

        val originalContent = file.readText()

        // Create backup if enabled
        val backupPath = if (createBackup) {
            val backup = File("$filePath.bak")
            backup.writeText(originalContent)
            backup.absolutePath
        } else null

        // Try to find and replace the original code
        val normalizedOriginal = normalizeWhitespace(patch.original)
        val normalizedContent = normalizeWhitespace(originalContent)

        if (!normalizedContent.contains(normalizedOriginal)) {
            // Try line-by-line matching for partial matches
            val replaced = tryLineByLineReplace(originalContent, patch.original, patch.patched)
            if (replaced != null) {
                file.writeText(replaced)
                return ApplyResult(filePath = filePath, applied = true, backupPath = backupPath)
            }

            return ApplyResult(
                filePath = filePath,
                applied = false,
                backupPath = backupPath,
                errorMessage = "Could not find original code in file"
            )
        }

        val newContent = replacePreservingIndent(originalContent, patch.original, patch.patched)
        file.writeText(newContent)

        return ApplyResult(filePath = filePath, applied = true, backupPath = backupPath)
    }

    fun restore(applyResult: ApplyResult): Boolean {
        val backupPath = applyResult.backupPath ?: return false
        val backup = File(backupPath)
        if (!backup.exists()) return false

        val target = File(applyResult.filePath)
        backup.copyTo(target, overwrite = true)
        backup.delete()
        return true
    }

    internal fun normalizeWhitespace(text: String): String {
        return text.lines()
            .joinToString("\n") { it.trim() }
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    internal fun replacePreservingIndent(content: String, original: String, replacement: String): String {
        val originalLines = original.lines().map { it.trim() }.filter { it.isNotBlank() }
        val contentLines = content.lines()

        // Find the start of the original block in content
        for (i in contentLines.indices) {
            if (contentLines[i].trim() == originalLines.firstOrNull()) {
                // Check if subsequent lines match
                var matched = true
                var matchEnd = i
                var origIdx = 0
                for (j in i until contentLines.size) {
                    val trimmed = contentLines[j].trim()
                    if (trimmed.isBlank()) continue
                    if (origIdx < originalLines.size && trimmed == originalLines[origIdx]) {
                        origIdx++
                        matchEnd = j
                    } else if (origIdx > 0) {
                        matched = false
                        break
                    }
                    if (origIdx >= originalLines.size) break
                }
                matched = matched && origIdx >= originalLines.size

                if (matched) {
                    // Detect indentation from the first matched line
                    val indent = contentLines[i].takeWhile { it.isWhitespace() }
                    val indentedReplacement = replacement.lines().joinToString("\n") { line ->
                        if (line.isBlank()) line else "$indent$line"
                    }

                    val result = contentLines.toMutableList()
                    for (k in matchEnd downTo i) {
                        result.removeAt(k)
                    }
                    result.add(i, indentedReplacement)
                    return result.joinToString("\n")
                }
            }
        }

        // Fallback: simple string replacement
        return content.replace(original, replacement)
    }

    internal fun tryLineByLineReplace(content: String, original: String, replacement: String): String? {
        val contentLines = content.lines()
        val originalLines = original.lines().map { it.trim() }.filter { it.isNotBlank() }

        if (originalLines.isEmpty()) return null

        // Find a unique line from the original
        val keyLine = originalLines.maxByOrNull { it.length } ?: return null

        for (i in contentLines.indices) {
            if (contentLines[i].trim() == keyLine) {
                val indent = contentLines[i].takeWhile { it.isWhitespace() }
                val indentedReplacement = replacement.lines().joinToString("\n") { line ->
                    if (line.isBlank()) line else "$indent$line"
                }
                val result = contentLines.toMutableList()
                result[i] = indentedReplacement
                return result.joinToString("\n")
            }
        }
        return null
    }
}
