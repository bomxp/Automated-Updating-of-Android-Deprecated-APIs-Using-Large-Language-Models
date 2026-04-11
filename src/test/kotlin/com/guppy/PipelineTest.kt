package com.guppy

import com.guppy.detector.DeprecatedApiDetector
import com.guppy.model.DeprecatedApiInfo
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PipelineTest {

    private val testApis = listOf(
        DeprecatedApiInfo(
            className = "android.content.res.Resources",
            methodName = "getColor(int)",
            deprecatedSinceApi = 23,
            replacementApi = "ContextCompat.getColor(Context, int)",
            replacementSinceApi = 23
        )
    )

    @Test
    fun `pipeline detects usages in sample directory`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "SampleActivity.kt")
        sourceFile.writeText("""
            package com.example
            import android.content.res.Resources

            class SampleActivity {
                fun loadColor(resources: Resources): Int {
                    val color = resources.getColor(R.color.primary)
                    return color
                }
            }
        """.trimIndent())

        val detector = DeprecatedApiDetector(testApis)
        val usages = detector.detectInDirectory(tempDir)

        assertTrue(usages.isNotEmpty(), "Pipeline should detect deprecated API usages")
        assertEquals(1, usages.size)
        assertEquals("getColor(int)", usages[0].apiInfo.methodName)
    }

    @Test
    fun `pipeline handles empty directory`(@TempDir tempDir: File) {
        val detector = DeprecatedApiDetector(testApis)
        val usages = detector.detectInDirectory(tempDir)
        assertTrue(usages.isEmpty())
    }

    @Test
    fun `pipeline handles directory with no deprecated usages`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Clean.kt")
        sourceFile.writeText("""
            package com.example

            class Clean {
                fun doSomething(): Int {
                    return 42
                }
            }
        """.trimIndent())

        val detector = DeprecatedApiDetector(testApis)
        val usages = detector.detectInDirectory(tempDir)
        assertTrue(usages.isEmpty())
    }

    @Test
    fun `pipeline detects multiple usages in same file`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "MultiUsage.kt")
        sourceFile.writeText("""
            package com.example
            import android.content.res.Resources

            class MultiUsage {
                fun color1(resources: Resources) = resources.getColor(R.color.a)
                fun color2(resources: Resources) = resources.getColor(R.color.b)
            }
        """.trimIndent())

        val detector = DeprecatedApiDetector(testApis)
        val usages = detector.detectInDirectory(tempDir)
        assertEquals(2, usages.size)
    }

    @Test
    fun `pipeline detects usages across multiple files`(@TempDir tempDir: File) {
        File(tempDir, "A.kt").writeText("""
            class A { fun f() = resources.getColor(1) }
        """.trimIndent())
        File(tempDir, "B.kt").writeText("""
            class B { fun f() = resources.getColor(2) }
        """.trimIndent())

        val detector = DeprecatedApiDetector(testApis)
        val usages = detector.detectInDirectory(tempDir)
        assertEquals(2, usages.size)
    }
}
