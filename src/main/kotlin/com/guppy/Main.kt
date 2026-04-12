package com.guppy

import com.guppy.applier.PatchApplier
import com.guppy.detector.DeprecatedApiDetector
import com.guppy.extractor.ContextExtractor
import com.guppy.generator.PatchGenerator
import com.guppy.generator.TestGenerator
import com.guppy.llm.ClaudeClient
import com.guppy.refinement.IterativeRefiner
import com.guppy.report.ReportGenerator
import com.guppy.validation.MultiApiValidator
import java.io.File

fun main(args: Array<String>) {
    // Demo mode: chay pipeline voi mock responses, khong can API key
    if (args.isNotEmpty() && args[0] == "demo") {
        val sourceDir = if (args.size > 1) java.io.File(args[1]) else null
        runDemo(sourceDir)
        return
    }

    val config = parseArgs(args) ?: return

    val client = ClaudeClient(
        apiKey = config.apiKey,
        model = config.model
    )

    val pipeline = Pipeline(
        detector = DeprecatedApiDetector(),
        extractor = ContextExtractor(),
        patchGenerator = PatchGenerator(client),
        testGenerator = TestGenerator(client),
        validator = MultiApiValidator(),
        refiner = IterativeRefiner(client = client, maxIterations = config.maxRefinements),
        applier = PatchApplier(createBackup = true),
        reportGenerator = ReportGenerator(),
        enableRefinement = config.enableRefinement,
        enableAutoApply = config.autoApply,
        reportOutputDir = config.reportDir
    )

    val results = pipeline.run(config.sourceDir)
    val exitCode = if (results.all { it.success }) 0 else 1
    kotlin.system.exitProcess(exitCode)
}

data class CliConfig(
    val sourceDir: File,
    val apiKey: String,
    val model: String = "claude-sonnet-4-20250514",
    val enableRefinement: Boolean = true,
    val maxRefinements: Int = 5,
    val autoApply: Boolean = false,
    val reportDir: File? = null
)

fun parseArgs(args: Array<String>): CliConfig? {
    if (args.isEmpty() || args[0] == "--help" || args[0] == "-h") {
        printUsage()
        return null
    }

    val sourceDir = File(args[0])
    if (!sourceDir.exists() || !sourceDir.isDirectory) {
        println("Error: '${args[0]}' is not a valid directory")
        return null
    }

    var apiKey = System.getenv("ANTHROPIC_API_KEY") ?: ""
    var model = "claude-sonnet-4-20250514"
    var enableRefinement = true
    var maxRefinements = 5
    var autoApply = false
    var reportDir: File? = null

    var i = 1
    while (i < args.size) {
        when (args[i]) {
            "--api-key" -> { apiKey = args.getOrElse(i + 1) { "" }; i += 2 }
            "--model" -> { model = args.getOrElse(i + 1) { model }; i += 2 }
            "--no-refine" -> { enableRefinement = false; i++ }
            "--max-refine" -> { maxRefinements = args.getOrElse(i + 1) { "5" }.toIntOrNull() ?: 5; i += 2 }
            "--auto-apply" -> { autoApply = true; i++ }
            "--report-dir" -> { reportDir = File(args.getOrElse(i + 1) { "report" }); i += 2 }
            else -> { println("Unknown option: ${args[i]}"); i++ }
        }
    }

    if (apiKey.isBlank()) {
        println("Error: ANTHROPIC_API_KEY not set. Use --api-key <key> or set the environment variable.")
        return null
    }

    return CliConfig(
        sourceDir = sourceDir,
        apiKey = apiKey,
        model = model,
        enableRefinement = enableRefinement,
        maxRefinements = maxRefinements,
        autoApply = autoApply,
        reportDir = reportDir
    )
}

fun printUsage() {
    println("""
        GUPPY — Automated Android Deprecated API Update Pipeline

        Usage: guppy <source-directory> [options]
               guppy demo [source-directory]

        Commands:
          demo                  Chay demo tuong tac (khong can API key)

        Options:
          --api-key <key>       Anthropic API key (or set ANTHROPIC_API_KEY env var)
          --model <model>       Claude model to use (default: claude-sonnet-4-20250514)
          --no-refine           Disable iterative refinement
          --max-refine <n>      Max refinement iterations (default: 5)
          --auto-apply          Automatically apply successful patches to source files
          --report-dir <dir>    Save JSON/text reports to directory
          -h, --help            Show this help message

        Examples:
          guppy ./app/src/main/java
          guppy ./src --auto-apply --report-dir ./output
          guppy ./src --model claude-opus-4-20250514 --max-refine 10
    """.trimIndent())
}
