package com.killibre.app.shizuku

import com.killibre.app.data.AppOpsMode
import com.killibre.app.data.ExecutionBackend
import com.killibre.app.domain.AppOpsParser

data class AppOpsQueryResult(
    val mode: AppOpsMode,
    val backend: ExecutionBackend,
    val rawOutput: String,
    val error: String? = null
)

data class AppOpsMutationResult(
    val success: Boolean,
    val verifiedMode: AppOpsMode,
    val backend: ExecutionBackend,
    val rawOutput: String,
    val message: String
)

class AppOpsController(
    private val shizukuManager: ShizukuManager,
    private val rootShellExecutor: RootShellExecutor
) {

    suspend fun resolveBackend(): ExecutionBackend {
        shizukuManager.refreshState()
        if (shizukuManager.state.value.isReady) {
            return ExecutionBackend.SHIZUKU
        }
        if (rootShellExecutor.isRootAvailable()) {
            return ExecutionBackend.ROOT
        }
        return ExecutionBackend.PC_ADB_ONLY
    }

    suspend fun queryOp(
        pkg: String,
        op: String = AppOpsParser.OP_PLAY_AUDIO,
        resolvedBackend: ExecutionBackend? = null
    ): AppOpsQueryResult {
        val backend = resolvedBackend ?: resolveBackend()
        if (!AppOpsParser.isValidPackageName(pkg)) {
            return AppOpsQueryResult(
                mode = AppOpsMode.ERROR,
                backend = backend,
                rawOutput = "",
                error = "Invalid Android package name."
            )
        }
        if (backend == ExecutionBackend.PC_ADB_ONLY) {
            return AppOpsQueryResult(
                mode = AppOpsMode.UNKNOWN,
                backend = backend,
                rawOutput = "",
                error = null
            )
        }

        val cmd = arrayOf("appops", "get", pkg.trim(), op)
        val result = executeWithBackend(backend, cmd)
        val combined = buildString {
            append(result.stdout)
            if (result.stderr.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(result.stderr)
            }
        }.trim()

        val mode = if (result.isSuccess) {
            AppOpsParser.parseAppOpsOutput(combined, op)
        } else {
            val parsed = AppOpsParser.parseAppOpsOutput(combined, op)
            if (parsed == AppOpsMode.UNKNOWN) AppOpsMode.ERROR else parsed
        }

        return AppOpsQueryResult(
            mode = mode,
            backend = backend,
            rawOutput = combined,
            error = if (!result.isSuccess) combined.ifBlank { "Exit code ${result.exitCode}" } else null
        )
    }

    suspend fun setOp(
        pkg: String,
        op: String = AppOpsParser.OP_PLAY_AUDIO,
        deny: Boolean,
        resolvedBackend: ExecutionBackend? = null
    ): AppOpsMutationResult {
        val backend = resolvedBackend ?: resolveBackend()
        if (!AppOpsParser.isValidPackageName(pkg)) {
            return AppOpsMutationResult(
                success = false,
                verifiedMode = AppOpsMode.ERROR,
                backend = backend,
                rawOutput = "",
                message = "Invalid package name."
            )
        }
        if (backend == ExecutionBackend.PC_ADB_ONLY) {
            return AppOpsMutationResult(
                success = false,
                verifiedMode = AppOpsMode.UNKNOWN,
                backend = backend,
                rawOutput = "",
                message = "Shizuku or Root is not active. Use the PC ADB command below."
            )
        }

        val targetMode = if (deny) "deny" else "allow"
        val setCmd = arrayOf("appops", "set", pkg.trim(), op, targetMode)
        val setResult = executeWithBackend(backend, setCmd)

        // Always re-query appops get to verify the override stuck on this device.
        val verify = queryOp(pkg, op, resolvedBackend = backend)
        val expectedMode = if (deny) AppOpsMode.DENIED else AppOpsMode.ALLOWED
        val success = setResult.isSuccess && (
            verify.mode == expectedMode ||
                (!deny && verify.mode == AppOpsMode.DEFAULT)
            )

        val message = if (success) {
            if (deny) "$op blocked for ${pkg.trim()} via ${backend.label}."
            else "$op restored for ${pkg.trim()} via ${backend.label}."
        } else {
            verify.error
                ?: setResult.stderr.ifBlank { "AppOps verification returned ${verify.mode.label}." }
        }

        return AppOpsMutationResult(
            success = success,
            verifiedMode = verify.mode,
            backend = backend,
            rawOutput = verify.rawOutput.ifBlank { setResult.stderr },
            message = message
        )
    }

    suspend fun listPackagesViaShell(backend: ExecutionBackend): List<String> {
        if (backend == ExecutionBackend.PC_ADB_ONLY) return emptyList()
        val result = executeWithBackend(backend, arrayOf("pm", "list", "packages"))
        if (!result.isSuccess) return emptyList()
        return result.stdout.lines()
            .mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("package:")) {
                    trimmed.removePrefix("package:").trim()
                } else {
                    null
                }
            }
    }

    private suspend fun executeWithBackend(
        backend: ExecutionBackend,
        cmd: Array<String>
    ): ShellExecResult {
        return when (backend) {
            ExecutionBackend.SHIZUKU -> shizukuManager.exec(cmd)
            ExecutionBackend.ROOT -> rootShellExecutor.exec(cmd)
            ExecutionBackend.PC_ADB_ONLY -> ShellExecResult(-1, "", "PC ADB only")
        }
    }
}
