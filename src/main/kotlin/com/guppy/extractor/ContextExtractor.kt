package com.guppy.extractor

import com.guppy.model.ApiContext
import com.guppy.model.DeprecatedApiUsage
import java.io.File

class ContextExtractor {

    fun extract(usage: DeprecatedApiUsage): ApiContext {
        val file = File(usage.filePath)
        if (!file.exists()) {
            return ApiContext(
                usage = usage,
                methodBody = usage.lineContent,
                className = "Unknown",
                imports = emptyList(),
                classBody = usage.lineContent
            )
        }
        val lines = file.readLines()
        val imports = extractImports(lines)
        val className = extractClassName(lines)
        val methodBody = extractMethodBody(lines, usage.lineNumber - 1)
        val classBody = extractClassBody(lines)

        return ApiContext(
            usage = usage.copy(surroundingMethod = methodBody),
            methodBody = methodBody,
            className = className,
            imports = imports,
            classBody = classBody
        )
    }

    internal fun extractImports(lines: List<String>): List<String> {
        return lines.filter { it.trim().startsWith("import ") }
            .map { it.trim() }
    }

    internal fun extractClassName(lines: List<String>): String {
        for (line in lines) {
            val match = CLASS_PATTERN.find(line)
            if (match != null) {
                return match.groupValues[1]
            }
        }
        return "Unknown"
    }

    internal fun extractMethodBody(lines: List<String>, targetLine: Int): String {
        if (targetLine < 0 || targetLine >= lines.size) return ""

        // Walk backwards to find method start
        var methodStart = targetLine
        var braceCount = 0
        for (i in targetLine downTo 0) {
            val line = lines[i]
            braceCount += line.count { it == '}' } - line.count { it == '{' }
            if (braceCount <= 0 && METHOD_PATTERN.containsMatchIn(line)) {
                methodStart = i
                break
            }
            if (i == 0) methodStart = 0
        }

        // Walk forward to find method end
        var methodEnd = targetLine
        braceCount = 0
        for (i in methodStart until lines.size) {
            braceCount += lines[i].count { it == '{' } - lines[i].count { it == '}' }
            if (braceCount <= 0 && i > methodStart) {
                methodEnd = i
                break
            }
            if (i == lines.size - 1) methodEnd = i
        }

        return lines.subList(methodStart, (methodEnd + 1).coerceAtMost(lines.size))
            .joinToString("\n")
    }

    internal fun extractClassBody(lines: List<String>): String {
        var classStart = -1
        var classEnd = lines.size - 1

        for (i in lines.indices) {
            if (CLASS_PATTERN.containsMatchIn(lines[i])) {
                classStart = i
                break
            }
        }
        if (classStart == -1) return lines.joinToString("\n")

        var braceCount = 0
        for (i in classStart until lines.size) {
            braceCount += lines[i].count { it == '{' } - lines[i].count { it == '}' }
            if (braceCount <= 0 && i > classStart) {
                classEnd = i
                break
            }
        }

        return lines.subList(classStart, (classEnd + 1).coerceAtMost(lines.size))
            .joinToString("\n")
    }

    companion object {
        private val CLASS_PATTERN = Regex("""(?:class|object)\s+(\w+)""")
        private val METHOD_PATTERN = Regex("""(?:fun|private fun|public fun|override fun|internal fun|protected fun)\s+\w+""")
    }
}
