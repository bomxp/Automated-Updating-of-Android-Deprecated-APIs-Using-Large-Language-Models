package com.guppy.extractor

import com.guppy.model.DeprecatedApiInfo
import com.guppy.model.DeprecatedApiUsage
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ContextExtractorTest {

    private lateinit var extractor: ContextExtractor

    private val sampleApi = DeprecatedApiInfo(
        className = "android.content.res.Resources",
        methodName = "getColor(int)",
        deprecatedSinceApi = 23,
        replacementApi = "ContextCompat.getColor(Context, int)",
        replacementSinceApi = 23
    )

    @BeforeEach
    fun setUp() {
        extractor = ContextExtractor()
    }

    @Test
    fun `extract returns correct class name`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "MyActivity.kt")
        sourceFile.writeText("""
            package com.example
            import android.content.res.Resources

            class MyActivity {
                fun loadColor(resources: Resources) {
                    val color = resources.getColor(R.color.primary)
                }
            }
        """.trimIndent())

        val usage = DeprecatedApiUsage(
            filePath = sourceFile.absolutePath,
            lineNumber = 6,
            lineContent = "val color = resources.getColor(R.color.primary)",
            apiInfo = sampleApi
        )

        val context = extractor.extract(usage)
        assertEquals("MyActivity", context.className)
    }

    @Test
    fun `extract returns imports`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Test.kt")
        sourceFile.writeText("""
            package com.example
            import android.content.res.Resources
            import android.os.Bundle

            class Test {
                fun f() { resources.getColor(1) }
            }
        """.trimIndent())

        val usage = DeprecatedApiUsage(
            filePath = sourceFile.absolutePath,
            lineNumber = 6,
            lineContent = "fun f() { resources.getColor(1) }",
            apiInfo = sampleApi
        )

        val context = extractor.extract(usage)
        assertEquals(2, context.imports.size)
        assertTrue(context.imports.any { it.contains("Resources") })
        assertTrue(context.imports.any { it.contains("Bundle") })
    }

    @Test
    fun `extract returns method body containing the deprecated usage`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Test.kt")
        sourceFile.writeText("""
            package com.example

            class Test {
                fun other() {
                    println("hello")
                }

                fun loadColor() {
                    val x = 1
                    val color = resources.getColor(R.color.primary)
                    return color
                }
            }
        """.trimIndent())

        val usage = DeprecatedApiUsage(
            filePath = sourceFile.absolutePath,
            lineNumber = 10,
            lineContent = "val color = resources.getColor(R.color.primary)",
            apiInfo = sampleApi
        )

        val context = extractor.extract(usage)
        assertTrue(context.methodBody.contains("getColor"))
        assertTrue(context.methodBody.contains("fun loadColor"))
    }

    @Test
    fun `extract handles non-existent file gracefully`() {
        val usage = DeprecatedApiUsage(
            filePath = "/nonexistent/file.kt",
            lineNumber = 1,
            lineContent = "resources.getColor(1)",
            apiInfo = sampleApi
        )

        val context = extractor.extract(usage)
        assertEquals("Unknown", context.className)
        assertEquals(emptyList<String>(), context.imports)
    }

    @Test
    fun `extractImports filters import lines`() {
        val lines = listOf(
            "package com.example",
            "import android.os.Bundle",
            "import android.content.Context",
            "",
            "class Foo {"
        )

        val imports = extractor.extractImports(lines)
        assertEquals(2, imports.size)
        assertTrue(imports[0].startsWith("import"))
    }

    @Test
    fun `extractClassName finds class declaration`() {
        val lines = listOf(
            "package com.example",
            "",
            "class MyFragment : Fragment() {"
        )

        val name = extractor.extractClassName(lines)
        assertEquals("MyFragment", name)
    }

    @Test
    fun `extractClassName finds object declaration`() {
        val lines = listOf(
            "package com.example",
            "object Singleton {"
        )

        val name = extractor.extractClassName(lines)
        assertEquals("Singleton", name)
    }

    @Test
    fun `extractClassName returns Unknown when no class found`() {
        val lines = listOf("val x = 1", "fun f() {}")
        val name = extractor.extractClassName(lines)
        assertEquals("Unknown", name)
    }

    @Test
    fun `extractMethodBody handles out of bounds gracefully`() {
        val lines = listOf("line1", "line2")
        val body = extractor.extractMethodBody(lines, 10)
        assertEquals("", body)
    }

    @Test
    fun `extract sets default SDK versions`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Test.kt")
        sourceFile.writeText("class Test { fun f() { resources.getColor(1) } }")

        val usage = DeprecatedApiUsage(
            filePath = sourceFile.absolutePath,
            lineNumber = 1,
            lineContent = "resources.getColor(1)",
            apiInfo = sampleApi
        )

        val context = extractor.extract(usage)
        assertEquals(21, context.minSdkVersion)
        assertEquals(34, context.targetSdkVersion)
    }
}
