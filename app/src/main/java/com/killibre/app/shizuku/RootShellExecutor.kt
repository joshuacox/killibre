package com.killibre.app.shizuku

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class RootShellExecutor {

    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        val result = ShellUserService.executeProcess(
            args = listOf("su", "-c", "id"),
            timeoutSeconds = 3L
        )
        result.isSuccess && result.stdout.contains("uid=0")
    }

    suspend fun exec(cmd: Array<String>): ShellExecResult = withContext(Dispatchers.IO) {
        val args = cmd.toList()
        if (!ShellUserService.isCommandAllowlisted(args)) {
            return@withContext ShellExecResult(-1, "", "Command rejected by Killibre allowlist.")
        }

        // All allowlisted arguments are validated strictly (no spaces or shell metacharacters).
        val safeCommand = args.joinToString(" ")
        ShellUserService.executeProcess(
            args = listOf("su", "-c", safeCommand),
            timeoutSeconds = 5L
        )
    }
}
