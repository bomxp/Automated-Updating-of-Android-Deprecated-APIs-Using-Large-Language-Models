package com.guppy

import java.io.File

fun main(args: Array<String>) {
    val sourceDir = if (args.isNotEmpty()) {
        File(args[0])
    } else {
        println("Usage: guppy <source-directory>")
        println("  Scans Android source code for deprecated API usages and generates patches.")
        return
    }

    if (!sourceDir.exists() || !sourceDir.isDirectory) {
        println("Error: '$sourceDir' is not a valid directory")
        return
    }

    val pipeline = Pipeline()
    val results = pipeline.run(sourceDir)

    val exitCode = if (results.all { it.success }) 0 else 1
    kotlin.system.exitProcess(exitCode)
}
