package com.guppy.validation

import com.guppy.model.GeneratedTest
import com.guppy.model.ValidationResult
import java.io.File

class MultiApiValidator(
    private val workDir: File = File(System.getProperty("java.io.tmpdir"), "guppy-validation")
) {

    fun validate(test: GeneratedTest, apiLevels: List<Int> = listOf(test.oldApiLevel, test.newApiLevel)): List<ValidationResult> {
        return apiLevels.map { apiLevel ->
            validateAtApiLevel(test, apiLevel)
        }
    }

    internal fun validateAtApiLevel(test: GeneratedTest, apiLevel: Int): ValidationResult {
        return try {
            val testDir = prepareTestProject(test, apiLevel)
            val result = runGradleTest(testDir)
            parseTestResult(result, apiLevel)
        } catch (e: Exception) {
            ValidationResult(
                apiLevel = apiLevel,
                passed = false,
                errorMessage = "Validation error: ${e.message}",
                testOutput = e.stackTraceToString()
            )
        }
    }

    internal fun prepareTestProject(test: GeneratedTest, apiLevel: Int): File {
        val projectDir = File(workDir, "api-$apiLevel-${System.currentTimeMillis()}")
        projectDir.mkdirs()

        val srcDir = File(projectDir, "src/test/kotlin")
        srcDir.mkdirs()

        val testFile = File(srcDir, "${test.testClassName}.kt")
        val modifiedTest = injectApiLevel(test.testCode, apiLevel)
        testFile.writeText(modifiedTest)

        val buildFile = File(projectDir, "build.gradle.kts")
        buildFile.writeText(generateBuildFile(apiLevel))

        return projectDir
    }

    internal fun injectApiLevel(testCode: String, apiLevel: Int): String {
        return testCode.replace(
            Regex("""@Config\(sdk\s*=\s*\[.*?\]\)"""),
            "@Config(sdk = [$apiLevel])"
        )
    }

    internal fun runGradleTest(projectDir: File): ProcessResult {
        val gradlew = findGradleWrapper()
        val command = if (gradlew != null) {
            listOf(gradlew.absolutePath, "test", "--no-daemon")
        } else {
            listOf("gradle", "test", "--no-daemon")
        }

        val process = ProcessBuilder(command)
            .directory(projectDir)
            .redirectErrorStream(true)
            .start()

        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()

        return ProcessResult(exitCode, output)
    }

    internal fun parseTestResult(result: ProcessResult, apiLevel: Int): ValidationResult {
        return ValidationResult(
            apiLevel = apiLevel,
            passed = result.exitCode == 0,
            errorMessage = if (result.exitCode != 0) extractErrorMessage(result.output) else "",
            testOutput = result.output
        )
    }

    internal fun extractErrorMessage(output: String): String {
        val lines = output.lines()
        val errorLines = lines.filter {
            it.contains("FAILED") || it.contains("AssertionError") ||
                    it.contains("Exception") || it.contains("Error:")
        }
        return errorLines.take(5).joinToString("\n").ifEmpty { "Test failed (see full output)" }
    }

    private fun findGradleWrapper(): File? {
        var dir = File(System.getProperty("user.dir"))
        while (dir.parentFile != null) {
            val gradlew = File(dir, "gradlew")
            if (gradlew.exists()) return gradlew
            dir = dir.parentFile
        }
        return null
    }

    internal fun generateBuildFile(apiLevel: Int): String = """
        plugins {
            id("com.android.library") version "8.2.0"
            id("org.jetbrains.kotlin.android") version "1.9.22"
        }

        android {
            namespace = "com.guppy.validation.test"
            compileSdk = $apiLevel

            defaultConfig {
                minSdk = 21
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }

            testOptions {
                unitTests {
                    isIncludeAndroidResources = true
                }
            }
        }

        dependencies {
            testImplementation("junit:junit:4.13.2")
            testImplementation("org.robolectric:robolectric:4.11.1")
            testImplementation("androidx.test:core:1.5.0")
            testImplementation("androidx.test.ext:junit:1.1.5")
        }
    """.trimIndent()

    data class ProcessResult(val exitCode: Int, val output: String)
}
