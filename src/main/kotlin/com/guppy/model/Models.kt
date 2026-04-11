package com.guppy.model

import kotlinx.serialization.Serializable

@Serializable
data class DeprecatedApiInfo(
    val className: String,
    val methodName: String,
    val deprecatedSinceApi: Int,
    val replacementApi: String,
    val replacementSinceApi: Int,
    val description: String = ""
)

data class DeprecatedApiUsage(
    val filePath: String,
    val lineNumber: Int,
    val lineContent: String,
    val apiInfo: DeprecatedApiInfo,
    val surroundingMethod: String = ""
)

data class ApiContext(
    val usage: DeprecatedApiUsage,
    val methodBody: String,
    val className: String,
    val imports: List<String>,
    val classBody: String,
    val minSdkVersion: Int = 21,
    val targetSdkVersion: Int = 34
)

data class PatchResult(
    val original: String,
    val patched: String,
    val explanation: String,
    val hasVersionCheck: Boolean,
    val usesReplacementApi: Boolean
)

data class GeneratedTest(
    val testCode: String,
    val testClassName: String,
    val oldApiLevel: Int,
    val newApiLevel: Int
)

data class ValidationResult(
    val apiLevel: Int,
    val passed: Boolean,
    val errorMessage: String = "",
    val testOutput: String = ""
)

data class PipelineResult(
    val usage: DeprecatedApiUsage,
    val patch: PatchResult?,
    val test: GeneratedTest?,
    val validations: List<ValidationResult>,
    val success: Boolean,
    val failureReason: String = ""
)
