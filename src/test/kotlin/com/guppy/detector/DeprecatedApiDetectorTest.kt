package com.guppy.detector

import com.guppy.model.DeprecatedApiInfo
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DeprecatedApiDetectorTest {

    private lateinit var detector: DeprecatedApiDetector

    private val testApis = listOf(
        DeprecatedApiInfo(
            className = "android.content.res.Resources",
            methodName = "getColor(int)",
            deprecatedSinceApi = 23,
            replacementApi = "ContextCompat.getColor(Context, int)",
            replacementSinceApi = 23
        ),
        DeprecatedApiInfo(
            className = "android.net.ConnectivityManager",
            methodName = "getActiveNetworkInfo()",
            deprecatedSinceApi = 29,
            replacementApi = "ConnectivityManager.getActiveNetwork()",
            replacementSinceApi = 23
        ),
        DeprecatedApiInfo(
            className = "android.view.View",
            methodName = "setBackgroundDrawable(Drawable)",
            deprecatedSinceApi = 16,
            replacementApi = "View.setBackground(Drawable)",
            replacementSinceApi = 16
        )
    )

    @BeforeEach
    fun setUp() {
        detector = DeprecatedApiDetector(testApis)
    }

    @Test
    fun `detect finds getColor usage`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "TestActivity.kt")
        sourceFile.writeText("""
            package com.example

            import android.content.res.Resources

            class TestActivity {
                fun loadColor(resources: Resources) {
                    val color = resources.getColor(R.color.primary)
                }
            }
        """.trimIndent())

        val usages = detector.detect(sourceFile)

        assertTrue(usages.isNotEmpty(), "Should detect getColor usage")
        assertEquals("getColor(int)", usages[0].apiInfo.methodName)
        assertEquals(23, usages[0].apiInfo.deprecatedSinceApi)
    }

    @Test
    fun `detect finds getActiveNetworkInfo usage`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "NetworkHelper.kt")
        sourceFile.writeText("""
            package com.example

            import android.net.ConnectivityManager

            class NetworkHelper(private val cm: ConnectivityManager) {
                fun isConnected(): Boolean {
                    val info = cm.getActiveNetworkInfo()
                    return info?.isConnected == true
                }
            }
        """.trimIndent())

        val usages = detector.detect(sourceFile)

        assertTrue(usages.isNotEmpty(), "Should detect getActiveNetworkInfo usage")
        assertEquals("getActiveNetworkInfo()", usages[0].apiInfo.methodName)
    }

    @Test
    fun `detect ignores comments`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Commented.kt")
        sourceFile.writeText("""
            package com.example

            class Commented {
                // val color = resources.getColor(R.color.primary)
                /* resources.getColor(id) */
                * resources.getColor(id)
            }
        """.trimIndent())

        val usages = detector.detect(sourceFile)
        assertTrue(usages.isEmpty(), "Should not detect deprecated API in comments")
    }

    @Test
    fun `detect returns empty for non-existent file`() {
        val usages = detector.detect(File("/nonexistent/path.kt"))
        assertTrue(usages.isEmpty())
    }

    @Test
    fun `detect returns correct line numbers`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "LineNumbers.kt")
        sourceFile.writeText("""
            package com.example

            class Test {
                fun method1() {}
                fun method2() {
                    val color = resources.getColor(R.color.primary)
                }
            }
        """.trimIndent())

        val usages = detector.detect(sourceFile)
        assertTrue(usages.isNotEmpty())
        assertEquals(6, usages[0].lineNumber)
    }

    @Test
    fun `detectInDirectory scans multiple files`(@TempDir tempDir: File) {
        File(tempDir, "A.kt").writeText("""
            class A {
                fun f() { resources.getColor(1) }
            }
        """.trimIndent())
        File(tempDir, "B.java").writeText("""
            class B {
                void f() { cm.getActiveNetworkInfo(); }
            }
        """)

        val usages = detector.detectInDirectory(tempDir)
        assertTrue(usages.size >= 2, "Should find usages in both files")
    }

    @Test
    fun `detectInDirectory returns empty for non-existent directory`() {
        val usages = detector.detectInDirectory(File("/nonexistent"))
        assertTrue(usages.isEmpty())
    }

    @Test
    fun `matchesApiUsage detects method call patterns`() {
        val api = testApis[0] // getColor
        assertTrue(detector.matchesApiUsage("val c = resources.getColor(R.color.x)", api))
        assertTrue(detector.matchesApiUsage("Resources.getColor(id)", api))
        assertFalse(detector.matchesApiUsage("// resources.getColor(id)", api))
        assertFalse(detector.matchesApiUsage("val x = 42", api))
    }

    @Test
    fun `loadDefaultDatabase loads from resources`() {
        val db = DeprecatedApiDetector.loadDefaultDatabase()
        assertTrue(db.isNotEmpty(), "Default database should not be empty")
        assertTrue(db.any { it.methodName.contains("getColor") })
    }

    @Test
    fun `loadDatabaseFromFile returns empty for non-existent file`() {
        val db = DeprecatedApiDetector.loadDatabaseFromFile(File("/nonexistent.json"))
        assertTrue(db.isEmpty())
    }

    @Test
    fun `detect finds setBackgroundDrawable usage`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "ViewHelper.kt")
        sourceFile.writeText("""
            package com.example
            import android.view.View
            import android.graphics.drawable.Drawable

            class ViewHelper {
                fun applyBackground(view: View, drawable: Drawable) {
                    view.setBackgroundDrawable(drawable)
                }
            }
        """.trimIndent())

        val usages = detector.detect(sourceFile)
        assertTrue(usages.isNotEmpty())
        assertEquals("setBackgroundDrawable(Drawable)", usages[0].apiInfo.methodName)
    }
}
