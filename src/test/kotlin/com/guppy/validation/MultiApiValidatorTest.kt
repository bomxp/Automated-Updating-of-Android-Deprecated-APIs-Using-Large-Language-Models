package com.guppy.validation

import com.guppy.model.GeneratedTest
import com.guppy.model.ValidationResult
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MultiApiValidatorTest {

    private lateinit var validator: MultiApiValidator

    private val sampleTest = GeneratedTest(
        testCode = """
            @RunWith(RobolectricTestRunner::class)
            class SampleTest {
                @Test
                @Config(sdk = [22])
                fun testOldApi() {
                    assertTrue(true)
                }

                @Test
                @Config(sdk = [23])
                fun testNewApi() {
                    assertTrue(true)
                }
            }
        """.trimIndent(),
        testClassName = "SampleTest",
        oldApiLevel = 22,
        newApiLevel = 23
    )

    @BeforeEach
    fun setUp(@TempDir tempDir: File) {
        validator = MultiApiValidator(workDir = tempDir)
    }

    @Test
    fun `injectApiLevel replaces Config annotation`() {
        val code = """
            @Config(sdk = [22])
            fun testOld() {}

            @Config(sdk = [23])
            fun testNew() {}
        """.trimIndent()

        val injected = validator.injectApiLevel(code, 28)
        assertTrue(injected.contains("@Config(sdk = [28])"))
        assertFalse(injected.contains("sdk = [22]"))
        assertFalse(injected.contains("sdk = [23]"))
    }

    @Test
    fun `injectApiLevel handles different whitespace`() {
        val code = "@Config(sdk  =  [21])\nfun test() {}"
        val injected = validator.injectApiLevel(code, 30)
        assertTrue(injected.contains("@Config(sdk = [30])"))
    }

    @Test
    fun `prepareTestProject creates directories and files`(@TempDir tempDir: File) {
        val localValidator = MultiApiValidator(workDir = tempDir)
        val projectDir = localValidator.prepareTestProject(sampleTest, 23)

        assertTrue(projectDir.exists())
        assertTrue(File(projectDir, "src/test/kotlin/SampleTest.kt").exists())
        assertTrue(File(projectDir, "build.gradle.kts").exists())
    }

    @Test
    fun `prepareTestProject injects correct API level`(@TempDir tempDir: File) {
        val localValidator = MultiApiValidator(workDir = tempDir)
        val projectDir = localValidator.prepareTestProject(sampleTest, 28)

        val testFile = File(projectDir, "src/test/kotlin/SampleTest.kt")
        val content = testFile.readText()
        assertTrue(content.contains("@Config(sdk = [28])"))
    }

    @Test
    fun `generateBuildFile contains Robolectric dependency`() {
        val buildContent = validator.generateBuildFile(28)
        assertTrue(buildContent.contains("robolectric"))
        assertTrue(buildContent.contains("junit"))
    }

    @Test
    fun `generateBuildFile uses correct compile SDK`() {
        val buildContent = validator.generateBuildFile(30)
        assertTrue(buildContent.contains("30"))
    }

    @Test
    fun `extractErrorMessage filters error lines`() {
        val output = """
            > Task :test
            com.example.SampleTest > testOldApi FAILED
                java.lang.AssertionError: Expected true
            com.example.SampleTest > testNewApi PASSED
            2 tests completed, 1 failed
        """.trimIndent()

        val errorMsg = validator.extractErrorMessage(output)
        assertTrue(errorMsg.contains("FAILED"))
    }

    @Test
    fun `extractErrorMessage returns default when no errors found`() {
        val output = "Some random output without errors"
        val errorMsg = validator.extractErrorMessage(output)
        assertEquals("Test failed (see full output)", errorMsg)
    }

    @Test
    fun `parseTestResult returns pass for exit code 0`() {
        val result = validator.parseTestResult(
            MultiApiValidator.ProcessResult(0, "BUILD SUCCESSFUL"),
            23
        )
        assertTrue(result.passed)
        assertEquals(23, result.apiLevel)
        assertEquals("", result.errorMessage)
    }

    @Test
    fun `parseTestResult returns fail for non-zero exit code`() {
        val result = validator.parseTestResult(
            MultiApiValidator.ProcessResult(1, "FAILED\nAssertionError"),
            22
        )
        assertFalse(result.passed)
        assertEquals(22, result.apiLevel)
        assertTrue(result.errorMessage.isNotBlank())
    }

    @Test
    fun `validate returns results for each API level`() {
        // This test verifies the validate method calls validateAtApiLevel for each level
        // Note: actual Gradle execution will fail in test environment, which is expected
        val results = validator.validate(sampleTest, listOf(22, 23))
        assertEquals(2, results.size)
        assertEquals(22, results[0].apiLevel)
        assertEquals(23, results[1].apiLevel)
    }
}
