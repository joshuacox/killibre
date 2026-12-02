package com.killibre.app.shizuku

import android.content.Context
import androidx.annotation.Keep
import com.killibre.app.BuildConfig
import com.killibre.app.domain.AppOpsParser
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

@Keep
class ShellUserService : IShellUserService.Stub {

    @Keep
    constructor()

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context)

    override fun destroy() {
        exitProcess(0)
    }

    override fun exit() {
        exitProcess(0)
    }

    override fun execCommand(cmd: Array<String>?): String {
        val args = cmd?.toList().orEmpty()
        if (!isCommandAllowlisted(args)) {
            return formatJsonResult(
                exitCode = -1,
                stdout = "",
                stderr = "Command rejected by Killibre allowlist."
            )
        }

        val result = executeProcess(args, timeoutSeconds = 5L)
        return formatJsonResult(
            exitCode = result.exitCode,
            stdout = result.stdout,
            stderr = result.stderr
        )
    }

    companion object {
        private val allowedOps = setOf(AppOpsParser.OP_PLAY_AUDIO, AppOpsParser.OP_VIBRATE)
        private val allowedModes = setOf("deny", "allow", "default")

        fun isCommandAllowlisted(args: List<String>): Boolean {
            if (args.isEmpty()) return false
            return when (args[0]) {
                "pm" -> args == listOf("pm", "list", "packages")
                "appops" -> when (args.getOrNull(1)) {
                    "get" -> args.size == 4 &&
                        AppOpsParser.isValidPackageName(args[2]) &&
                        (
                            args[3] in allowedOps || (
                                args[2] == BuildConfig.APPLICATION_ID &&
                                    args[3] == AppOpsParser.OP_RECEIVE_SENSITIVE_NOTIFICATIONS
                                )
                            )
                    "set" -> args.size == 5 &&
                        AppOpsParser.isValidPackageName(args[2]) &&
                        (
                            args[3] in allowedOps || (
                                args[2] == BuildConfig.APPLICATION_ID &&
                                    args[3] == AppOpsParser.OP_RECEIVE_SENSITIVE_NOTIFICATIONS
                                )
                            ) &&
                        args[4] in allowedModes
                    else -> false
                }
                else -> false
            }
        }

        internal fun executeProcess(args: List<String>, timeoutSeconds: Long): ShellExecResult {
            var process: Process? = null
            return try {
                val proc = ProcessBuilder(args)
                    .redirectErrorStream(false)
                    .start()
                process = proc

                runCatching { proc.outputStream.close() }

                var stdoutText = ""
                var stderrText = ""
                val outThread = Thread {
                    stdoutText = runCatching {
                        proc.inputStream.bufferedReader().use { it.readText() }
                    }.getOrDefault("")
                }.apply {
                    isDaemon = true
                    start()
                }
                val errThread = Thread {
                    stderrText = runCatching {
                        proc.errorStream.bufferedReader().use { it.readText() }
                    }.getOrDefault("")
                }.apply {
                    isDaemon = true
                    start()
                }

                val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                if (!finished) {
                    proc.destroyForcibly()
                    runCatching { proc.waitFor(500L, TimeUnit.MILLISECONDS) }
                    runCatching { outThread.join(500L) }
                    runCatching { errThread.join(500L) }
                    return ShellExecResult(
                        exitCode = -1,
                        stdout = stdoutText,
                        stderr = "Command timed out after $timeoutSeconds seconds."
                    )
                }

                runCatching { outThread.join(1_000L) }
                runCatching { errThread.join(1_000L) }
                ShellExecResult(
                    exitCode = proc.exitValue(),
                    stdout = stdoutText,
                    stderr = stderrText
                )
            } catch (t: Throwable) {
                ShellExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = t.message ?: t.javaClass.simpleName
                )
            } finally {
                process?.let { proc ->
                    runCatching { proc.inputStream.close() }
                    runCatching { proc.errorStream.close() }
                    runCatching { proc.outputStream.close() }
                    runCatching { proc.destroy() }
                }
            }
        }

        private fun formatJsonResult(exitCode: Int, stdout: String, stderr: String): String {
            return JSONObject().apply {
                put("exitCode", exitCode)
                put("stdout", stdout)
                put("stderr", stderr)
            }.toString()
        }
    }
}
