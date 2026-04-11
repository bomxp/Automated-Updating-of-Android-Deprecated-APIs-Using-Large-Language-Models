package com.guppy

import com.guppy.detector.DeprecatedApiDetector
import com.guppy.extractor.ContextExtractor
import com.guppy.generator.PatchGenerator
import com.guppy.generator.TestGenerator
import com.guppy.llm.ClaudeClient
import com.guppy.model.*
import com.guppy.refinement.IterativeRefiner
import com.guppy.validation.MultiApiValidator
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PipelineIntegrationTest {

    private lateinit var mockClient: ClaudeClient
    private lateinit var pipeline: Pipeline

    @BeforeEach
    fun setUp() {
        mockClient = mockk<ClaudeClient>()
    }

    @Test
    fun `full pipeline detects deprecated APIs in sample code`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "TestActivity.kt")
        sourceFile.writeText("""
            package com.example
            import android.content.res.Resources

            class TestActivity {
                fun loadColor(resources: Resources): Int {
                    val color = resources.getColor(R.color.primary)
                    return color
                }
            }
        """.trimIndent())

        val detector = DeprecatedApiDetector()
        val usages = detector.detectInDirectory(tempDir)

        assertTrue(usages.isNotEmpty(), "Should detect deprecated getColor usage")
        assertTrue(usages.any { it.apiInfo.methodName.contains("getColor") })
    }

    @Test
    fun `detector + extractor chain works end-to-end`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "NetworkHelper.kt")
        sourceFile.writeText("""
            package com.example
            import android.net.ConnectivityManager

            class NetworkHelper(private val cm: ConnectivityManager) {
                fun isOnline(): Boolean {
                    val info = cm.getActiveNetworkInfo()
                    return info?.isConnected == true
                }
            }
        """.trimIndent())

        val detector = DeprecatedApiDetector()
        val extractor = ContextExtractor()

        val usages = detector.detectInDirectory(tempDir)
        assertTrue(usages.isNotEmpty())

        val context = extractor.extract(usages[0])
        assertEquals("NetworkHelper", context.className)
        assertTrue(context.methodBody.contains("getActiveNetworkInfo"))
        assertTrue(context.imports.any { it.contains("ConnectivityManager") })
    }

    @Test
    fun `detector + extractor + patchgen chain with mocked LLM`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "ViewHelper.kt")
        sourceFile.writeText("""
            package com.example
            import android.view.View
            import android.graphics.drawable.Drawable

            class ViewHelper {
                fun applyBg(view: View, d: Drawable) {
                    view.setBackgroundDrawable(d)
                }
            }
        """.trimIndent())

        // Mock Claude API response
        every { mockClient.sendMessage(any(), any()) } returns """
            Here's the updated code:
            ```kotlin
            fun applyBg(view: View, d: Drawable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                    view.setBackground(d)
                } else {
                    view.setBackgroundDrawable(d)
                }
            }
            ```

            EXPLANATION:
            Added SDK_INT check to use setBackground on API 16+, falls back to setBackgroundDrawable.
        """.trimIndent()

        val detector = DeprecatedApiDetector()
        val extractor = ContextExtractor()
        val patchGen = PatchGenerator(mockClient)

        val usages = detector.detectInDirectory(tempDir)
        assertTrue(usages.isNotEmpty())

        val context = extractor.extract(usages[0])
        val patch = patchGen.generatePatch(context)

        assertTrue(patch.hasVersionCheck, "Patch should have version check")
        assertTrue(patch.patched.contains("setBackground"), "Patch should use replacement API")
        assertTrue(patch.patched.contains("setBackgroundDrawable"), "Patch should keep old API for compat")

        verify(exactly = 1) { mockClient.sendMessage(any(), any()) }
    }

    @Test
    fun `full pipeline with mocked LLM produces complete result`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "ColorLoader.kt")
        sourceFile.writeText("""
            package com.example
            import android.content.res.Resources

            class ColorLoader {
                fun getColor(resources: Resources): Int {
                    return resources.getColor(R.color.primary)
                }
            }
        """.trimIndent())

        // Mock patch generation response
        every { mockClient.sendMessage(match { it.contains("expert Android developer") }, any()) } returns """
            ```kotlin
            fun getColor(resources: Resources): Int {
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    ContextCompat.getColor(context, R.color.primary)
                } else {
                    resources.getColor(R.color.primary)
                }
            }
            ```
            EXPLANATION:
            Uses ContextCompat.getColor on API 23+
        """.trimIndent()

        // Mock test generation response
        every { mockClient.sendMessage(match { it.contains("expert Android test") }, any()) } returns """
            ```kotlin
            @RunWith(RobolectricTestRunner::class)
            class ColorLoaderTest {
                @Test
                @Config(sdk = [22])
                fun testGetColorOldApi() {
                    assertTrue(true)
                }

                @Test
                @Config(sdk = [23])
                fun testGetColorNewApi() {
                    assertTrue(true)
                }
            }
            ```
        """.trimIndent()

        val patchGen = PatchGenerator(mockClient)
        val testGen = TestGenerator(mockClient)

        val pipeline = Pipeline(
            detector = DeprecatedApiDetector(),
            extractor = ContextExtractor(),
            patchGenerator = patchGen,
            testGenerator = testGen,
            validator = MultiApiValidator(),
            refiner = IterativeRefiner(client = mockClient),
            enableRefinement = false // Skip refinement for this test
        )

        val results = pipeline.run(tempDir)

        assertTrue(results.isNotEmpty(), "Pipeline should produce results")
        val result = results[0]

        assertNotNull(result.patch)
        assertTrue(result.patch!!.hasVersionCheck)
        assertTrue(result.patch!!.patched.contains("ContextCompat"))

        assertNotNull(result.test)
        assertTrue(result.test!!.testCode.contains("ColorLoaderTest"))
    }

    @Test
    fun `pipeline processes multiple files in directory`(@TempDir tempDir: File) {
        File(tempDir, "A.kt").writeText("""
            import android.content.res.Resources
            class A { fun f(r: Resources) = r.getColor(1) }
        """.trimIndent())
        File(tempDir, "B.kt").writeText("""
            import android.view.View
            import android.graphics.drawable.Drawable
            class B { fun f(v: View, d: Drawable) { v.setBackgroundDrawable(d) } }
        """.trimIndent())

        val detector = DeprecatedApiDetector()
        val usages = detector.detectInDirectory(tempDir)

        assertTrue(usages.size >= 2, "Should find deprecated usages in both files")
    }

    @Test
    fun `pipeline scans sample android-app directory`() {
        val samplesDir = File("samples/android-app/src/main/java")
        if (!samplesDir.exists()) return // skip if samples not available

        val detector = DeprecatedApiDetector()
        val usages = detector.detectInDirectory(samplesDir)

        assertTrue(usages.isNotEmpty(), "Sample app should contain deprecated API usages")
        // Should find: getColor (x2), getDrawable, setBackgroundDrawable, getActiveNetworkInfo, getDeviceId
        assertTrue(usages.size >= 5, "Should find at least 5 deprecated usages, found ${usages.size}")
    }
}
