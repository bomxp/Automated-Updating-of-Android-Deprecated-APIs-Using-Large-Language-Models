package com.guppy

import com.guppy.applier.PatchApplier
import com.guppy.detector.DeprecatedApiDetector
import com.guppy.extractor.ContextExtractor
import com.guppy.generator.PatchGenerator
import com.guppy.generator.TestGenerator
import com.guppy.llm.ClaudeClient
import com.guppy.model.*
import com.guppy.refinement.FailureAnalyzer
import com.guppy.refinement.IterativeRefiner
import com.guppy.report.ReportGenerator
import com.guppy.validation.MultiApiValidator
import java.io.File

/**
 * Demo chay toan bo pipeline GUPPY KHONG can API key.
 * Su dung mock LLM responses de minh hoa luong hoat dong.
 *
 * Chay: ./gradlew run --args="demo"
 * Hoac: ./gradlew run --args="demo <thu-muc-nguon>"
 */
fun runDemo(sourceDir: File? = null) {
    val targetDir = sourceDir ?: File("samples/android-app/src/main/java")

    println("""
    ╔══════════════════════════════════════════════════════════════╗
    ║           GUPPY Pipeline — Demo (Khong can API key)         ║
    ╠══════════════════════════════════════════════════════════════╣
    ║  Pipeline tu dong cap nhat Android deprecated API bang LLM  ║
    ║  Demo nay su dung mock responses de minh hoa luong xu ly    ║
    ╚══════════════════════════════════════════════════════════════╝
    """.trimIndent())

    if (!targetDir.exists()) {
        println("  [!] Thu muc '${targetDir.path}' khong ton tai.")
        println("  [!] Tao file mau de demo...")
        createSampleFiles(targetDir)
    }

    println()
    println("  Thu muc quet: ${targetDir.absolutePath}")
    println()

    // ========================================
    // BUOC 1: Phat hien deprecated API
    // ========================================
    printStep(1, "PHAT HIEN DEPRECATED API", "DeprecatedApiDetector quet cac file .kt/.java")

    val detector = DeprecatedApiDetector()
    val usages = detector.detectInDirectory(targetDir)

    println("  Tim thay ${usages.size} deprecated API usage(s):")
    println()
    for ((i, usage) in usages.withIndex()) {
        println("  ${i + 1}. ${usage.apiInfo.className}.${usage.apiInfo.methodName}")
        println("     File: ${File(usage.filePath).name}:${usage.lineNumber}")
        println("     Code: ${usage.lineContent}")
        println("     Deprecated tu API ${usage.apiInfo.deprecatedSinceApi}")
        println("     Thay the bang: ${usage.apiInfo.replacementApi}")
        println()
    }

    if (usages.isEmpty()) {
        println("  Khong tim thay deprecated API nao. Ket thuc demo.")
        return
    }

    // Chon usage dau tien de demo chi tiet
    val demoUsage = usages[0]
    println("  → Chon usage #1 de demo chi tiet cac buoc tiep theo")
    println()
    waitForUser()

    // ========================================
    // BUOC 2: Trich xuat ngu canh
    // ========================================
    printStep(2, "TRICH XUAT NGU CANH", "ContextExtractor lay method, class, imports")

    val extractor = ContextExtractor()
    val context = extractor.extract(demoUsage)

    println("  Class name:  ${context.className}")
    println("  Min SDK:     ${context.minSdkVersion}")
    println("  Target SDK:  ${context.targetSdkVersion}")
    println("  Imports:")
    for (imp in context.imports) {
        println("    $imp")
    }
    println()
    println("  Method body:")
    println("  ┌─────────────────────────────────────────────")
    for (line in context.methodBody.lines()) {
        println("  │ $line")
    }
    println("  └─────────────────────────────────────────────")
    println()
    waitForUser()

    // ========================================
    // BUOC 3: Sinh patch bang LLM
    // ========================================
    printStep(3, "SINH PATCH (Claude API)", "PatchGenerator gui prompt den LLM, nhan lai code moi")

    println("  [Prompt gui den LLM]")
    val patchGen = PatchGenerator()
    val prompt = patchGen.buildUserPrompt(context)
    // Chi hien 5 dong dau
    val promptLines = prompt.lines()
    for (line in promptLines.take(8)) {
        println("    $line")
    }
    if (promptLines.size > 8) {
        println("    ... (${promptLines.size - 8} dong nua)")
    }
    println()

    // Mock response
    val mockPatch = generateMockPatch(demoUsage)
    println("  [LLM tra ve patch]")
    println("  ┌─────────────────────────────────────────────")
    for (line in mockPatch.patched.lines()) {
        println("  │ $line")
    }
    println("  └─────────────────────────────────────────────")
    println()
    println("  Co version check (Build.VERSION.SDK_INT): ${mockPatch.hasVersionCheck}")
    println("  Co dung replacement API:                  ${mockPatch.usesReplacementApi}")
    println("  Giai thich: ${mockPatch.explanation}")
    println()
    waitForUser()

    // ========================================
    // BUOC 4: Sinh test
    // ========================================
    printStep(4, "SINH TEST (Claude API)", "TestGenerator sinh Robolectric test cho 2 API levels")

    val mockTest = generateMockTest(demoUsage)
    println("  Test class: ${mockTest.testClassName}")
    println("  Old API level: ${mockTest.oldApiLevel} (truoc khi deprecated)")
    println("  New API level: ${mockTest.newApiLevel} (sau khi deprecated)")
    println()
    println("  [Test code sinh ra]")
    println("  ┌─────────────────────────────────────────────")
    for (line in mockTest.testCode.lines()) {
        println("  │ $line")
    }
    println("  └─────────────────────────────────────────────")
    println()
    waitForUser()

    // ========================================
    // BUOC 5: Validation tren nhieu API level
    // ========================================
    printStep(5, "VALIDATION DA API LEVEL", "MultiApiValidator chay test tren API ${mockTest.oldApiLevel} va ${mockTest.newApiLevel}")

    println("  Dang chay test tren API level ${mockTest.oldApiLevel}...")
    println("    → PASS (mock)")
    println()
    println("  Dang chay test tren API level ${mockTest.newApiLevel}...")
    println("    → PASS (mock)")
    println()

    val mockValidations = listOf(
        ValidationResult(mockTest.oldApiLevel, true),
        ValidationResult(mockTest.newApiLevel, true)
    )

    println("  Ket qua validation:")
    println("  ┌────────────┬────────┐")
    println("  │ API Level  │ Result │")
    println("  ├────────────┼────────┤")
    for (v in mockValidations) {
        println("  │ ${v.apiLevel.toString().padEnd(10)} │ ${if (v.passed) "PASS  " else "FAIL  "} │")
    }
    println("  └────────────┴────────┘")
    println()
    println("  → Tat ca API levels deu PASS. Khong can iterative refinement.")
    println()
    waitForUser()

    // ========================================
    // BUOC 6 (Giai thich): Iterative Refinement
    // ========================================
    printStep(6, "ITERATIVE REFINEMENT (bo qua)", "FailureAnalyzer + IterativeRefiner chi chay khi test FAIL")

    println("  Vi buoc 5 da PASS, buoc nay duoc bo qua.")
    println()
    println("  Neu test FAIL, luong xu ly se la:")
    println("    6a. FailureAnalyzer phan tich nguyen nhan:")
    println("        - COMPILATION_ERROR  → Sua ca patch va test")
    println("        - ASSERTION_FAILURE  → Sua test")
    println("        - RUNTIME_EXCEPTION  → Sua patch")
    println("        - API_NOT_FOUND      → Sua patch")
    println("    6b. IterativeRefiner gui loi + context den LLM de sinh lai")
    println("    6c. Chay lai validation (toi da 5 vong)")
    println()
    waitForUser()

    // ========================================
    // BUOC 7: Ap dung patch
    // ========================================
    printStep(7, "AP DUNG PATCH (tuy chon)", "PatchApplier thay code cu bang code moi trong file")

    println("  Truoc khi ap dung:")
    println("  ┌─────────────────────────────────────────────")
    println("  │ ${mockPatch.original}")
    println("  └─────────────────────────────────────────────")
    println()
    println("  Sau khi ap dung:")
    println("  ┌─────────────────────────────────────────────")
    for (line in mockPatch.patched.lines()) {
        println("  │ $line")
    }
    println("  └─────────────────────────────────────────────")
    println()
    println("  (Demo khong thay doi file that. Dung --auto-apply de ap dung that)")
    println()
    waitForUser()

    // ========================================
    // BUOC 8: Bao cao
    // ========================================
    printStep(8, "BAO CAO KET QUA", "ReportGenerator xuat report JSON va text")

    // Tao pipeline results cho tat ca usages
    val allResults = usages.map { usage ->
        val patch = generateMockPatch(usage)
        val test = generateMockTest(usage)
        PipelineResult(
            usage = usage,
            patch = patch,
            test = test,
            validations = listOf(
                ValidationResult(test.oldApiLevel, true),
                ValidationResult(test.newApiLevel, true)
            ),
            success = true
        )
    }

    val reportGen = ReportGenerator()
    val report = reportGen.generateReport(allResults)
    println(reportGen.toConsoleOutput(report))

    // ========================================
    // KET THUC
    // ========================================
    println("""
    ╔══════════════════════════════════════════════════════════════╗
    ║                    Demo hoan tat!                            ║
    ╠══════════════════════════════════════════════════════════════╣
    ║                                                              ║
    ║  De chay pipeline that voi Claude API:                       ║
    ║                                                              ║
    ║  export ANTHROPIC_API_KEY="sk-ant-api03-..."                 ║
    ║  ./gradlew run --args="./your-android-src"                   ║
    ║                                                              ║
    ║  Them --auto-apply de tu dong sua file                       ║
    ║  Them --report-dir ./output de luu bao cao                   ║
    ║                                                              ║
    ╚══════════════════════════════════════════════════════════════╝
    """.trimIndent())
}

// ====== Helper functions ======

private fun printStep(step: Int, title: String, description: String) {
    println("═".repeat(62))
    println("  BUOC $step: $title")
    println("  $description")
    println("═".repeat(62))
    println()
}

private fun waitForUser() {
    println("  [Nhan Enter de tiep tuc...]")
    try {
        readlnOrNull()
    } catch (_: Exception) {
        // Non-interactive mode - continue
    }
}

private fun generateMockPatch(usage: DeprecatedApiUsage): PatchResult {
    val api = usage.apiInfo
    val methodBase = api.methodName.substringBefore("(")
    val simpleClass = api.className.substringAfterLast(".")

    val patched = when {
        api.methodName.contains("getColor") -> """
            val color = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ContextCompat.getColor(context, R.color.primary)
            } else {
                @Suppress("DEPRECATION")
                resources.getColor(R.color.primary)
            }
        """.trimIndent()

        api.methodName.contains("getDrawable") -> """
            val drawable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                ContextCompat.getDrawable(context, R.drawable.ic_launcher)
            } else {
                @Suppress("DEPRECATION")
                resources.getDrawable(R.drawable.ic_launcher)
            }
        """.trimIndent()

        api.methodName.contains("setBackgroundDrawable") -> """
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                view.background = drawable
            } else {
                @Suppress("DEPRECATION")
                view.setBackgroundDrawable(drawable)
            }
        """.trimIndent()

        api.methodName.contains("getActiveNetworkInfo") -> """
            val isConnected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = cm.activeNetwork
                val capabilities = cm.getNetworkCapabilities(network)
                capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        """.trimIndent()

        api.methodName.contains("getDeviceId") -> """
            val deviceId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                tm.imei ?: "unknown"
            } else {
                @Suppress("DEPRECATION")
                tm.deviceId ?: "unknown"
            }
        """.trimIndent()

        else -> """
            if (Build.VERSION.SDK_INT >= ${api.replacementSinceApi}) {
                // Use new API: ${api.replacementApi}
            } else {
                // Keep deprecated API for backward compatibility
                ${usage.lineContent}
            }
        """.trimIndent()
    }

    return PatchResult(
        original = usage.lineContent,
        patched = patched,
        explanation = "Them Build.VERSION.SDK_INT check: dung ${api.replacementApi} tren API ${api.deprecatedSinceApi}+, giu API cu cho phien ban thap hon",
        hasVersionCheck = true,
        usesReplacementApi = true
    )
}

private fun generateMockTest(usage: DeprecatedApiUsage): GeneratedTest {
    val api = usage.apiInfo
    val oldApi = (api.deprecatedSinceApi - 1).coerceAtLeast(21)
    val newApi = api.deprecatedSinceApi
    val methodBase = api.methodName.substringBefore("(")
    val className = "${api.className.substringAfterLast(".")}${methodBase.replaceFirstChar { it.uppercase() }}Test"

    return GeneratedTest(
        testCode = """
            @RunWith(RobolectricTestRunner::class)
            class $className {

                @Test
                @Config(sdk = [$oldApi])
                fun `test ${methodBase} on old API $oldApi`() {
                    // Kiem tra deprecated API van hoat dong tren API $oldApi
                    // (truoc khi bi deprecated)
                    val result = callMethod()
                    assertNotNull(result)
                }

                @Test
                @Config(sdk = [$newApi])
                fun `test ${methodBase} on new API $newApi`() {
                    // Kiem tra replacement API hoat dong tren API $newApi
                    // (sau khi deprecated)
                    val result = callMethod()
                    assertNotNull(result)
                }
            }
        """.trimIndent(),
        testClassName = className,
        oldApiLevel = oldApi,
        newApiLevel = newApi
    )
}

private fun createSampleFiles(dir: File) {
    dir.mkdirs()
    File(dir, "SampleActivity.kt").writeText("""
        package com.example.sample

        import android.app.Activity
        import android.content.res.Resources
        import android.os.Bundle

        class SampleActivity : Activity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                val color = resources.getColor(R.color.primary)
            }
        }
    """.trimIndent())
    println("  [+] Tao file mau: ${dir.absolutePath}/SampleActivity.kt")
}
