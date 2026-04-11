package com.guppy.detector

import com.guppy.model.DeprecatedApiInfo
import com.guppy.model.DeprecatedApiUsage
import kotlinx.serialization.json.Json
import java.io.File

class DeprecatedApiDetector(
    private val apiDatabase: List<DeprecatedApiInfo> = loadDefaultDatabase()
) {

    fun detect(sourceFile: File): List<DeprecatedApiUsage> {
        if (!sourceFile.exists() || !sourceFile.isFile) return emptyList()
        val lines = sourceFile.readLines()
        val usages = mutableListOf<DeprecatedApiUsage>()

        for ((index, line) in lines.withIndex()) {
            for (apiInfo in apiDatabase) {
                if (matchesApiUsage(line, apiInfo)) {
                    usages.add(
                        DeprecatedApiUsage(
                            filePath = sourceFile.absolutePath,
                            lineNumber = index + 1,
                            lineContent = line.trim(),
                            apiInfo = apiInfo
                        )
                    )
                }
            }
        }
        return usages
    }

    fun detectInDirectory(directory: File, extensions: List<String> = listOf("kt", "java")): List<DeprecatedApiUsage> {
        if (!directory.exists() || !directory.isDirectory) return emptyList()
        return directory.walkTopDown()
            .filter { it.isFile && it.extension in extensions }
            .flatMap { detect(it) }
            .toList()
    }

    internal fun matchesApiUsage(line: String, apiInfo: DeprecatedApiInfo): Boolean {
        val methodBase = apiInfo.methodName.substringBefore("(")
        val simpleClass = apiInfo.className.substringAfterLast(".")
        val trimmed = line.trim()

        if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
            return false
        }

        // Match: object.methodName( or ClassName.methodName(
        if (trimmed.contains(".$methodBase(")) return true

        // Match: import of the deprecated class + method call
        if (trimmed.contains(methodBase) && trimmed.contains(simpleClass)) return true

        return false
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun loadDefaultDatabase(): List<DeprecatedApiInfo> {
            val stream = DeprecatedApiDetector::class.java.classLoader
                ?.getResourceAsStream("deprecated_apis.json")
                ?: return emptyList()
            val content = stream.bufferedReader().readText()
            return json.decodeFromString<List<DeprecatedApiInfo>>(content)
        }

        fun loadDatabaseFromFile(file: File): List<DeprecatedApiInfo> {
            if (!file.exists()) return emptyList()
            return json.decodeFromString<List<DeprecatedApiInfo>>(file.readText())
        }
    }
}
