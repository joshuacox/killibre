package com.killibre.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.killibre.app.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import rikka.shizuku.Shizuku

data class ShizukuState(
    val isInstalled: Boolean = false,
    val isBinderAlive: Boolean = false,
    val hasPermission: Boolean = false,
    val isServiceBound: Boolean = false,
    val uid: Int = -1,
    val errorMessage: String? = null
) {
    val isReady: Boolean get() = isBinderAlive && hasPermission
}

data class ShellExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

class ShizukuManager(private val context: Context) {

    private val _state = MutableStateFlow(ShizukuState())
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    private val bindMutex = Mutex()
    private val serviceLock = Any()

    private var userService: IShellUserService? = null
    private var pendingBindDeferred: CompletableDeferred<IShellUserService?>? = null

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, ShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = if (service != null && service.pingBinder()) {
                IShellUserService.Stub.asInterface(service)
            } else {
                null
            }
            val deferredToComplete: CompletableDeferred<IShellUserService?>?
            synchronized(serviceLock) {
                userService = stub
                deferredToComplete = pendingBindDeferred
                pendingBindDeferred = null
            }
            deferredToComplete?.complete(stub)
            refreshState()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            val deferredToComplete: CompletableDeferred<IShellUserService?>?
            synchronized(serviceLock) {
                userService = null
                deferredToComplete = pendingBindDeferred
                pendingBindDeferred = null
            }
            deferredToComplete?.complete(null)
            refreshState()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        val deferredToComplete: CompletableDeferred<IShellUserService?>?
        synchronized(serviceLock) {
            userService = null
            deferredToComplete = pendingBindDeferred
            pendingBindDeferred = null
        }
        deferredToComplete?.complete(null)
        refreshState()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                val granted = grantResult == PackageManager.PERMISSION_GRANTED
                _state.update {
                    it.copy(
                        hasPermission = granted,
                        errorMessage = if (granted) null else "Shizuku permission denied."
                    )
                }
                refreshState(preserveError = !granted)
            }
        }

    init {
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshState()
    }

    fun refreshState(preserveError: Boolean = false) {
        val installed = isShizukuAppInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val isPreV11 = if (binderAlive) {
            runCatching { Shizuku.isPreV11() }.getOrDefault(false)
        } else {
            false
        }
        val hasPerm = if (binderAlive && !isPreV11) {
            runCatching {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }
        val uid = if (binderAlive && hasPerm) {
            runCatching { Shizuku.getUid() }.getOrDefault(-1)
        } else {
            -1
        }
        val currentService = synchronized(serviceLock) { userService }
        val bound = runCatching { currentService?.asBinder()?.pingBinder() == true }
            .getOrDefault(false)

        _state.update { prev ->
            val nextError = when {
                isPreV11 -> "Shizuku version is too old (pre-v11)."
                hasPerm -> null
                preserveError -> prev.errorMessage
                else -> null
            }
            ShizukuState(
                isInstalled = installed,
                isBinderAlive = binderAlive,
                hasPermission = hasPerm,
                isServiceBound = bound,
                uid = uid,
                errorMessage = nextError
            )
        }
    }

    fun requestPermission() {
        refreshState()
        val current = _state.value
        if (!current.isBinderAlive) {
            _state.update { it.copy(errorMessage = "Shizuku service is not running.") }
            return
        }
        if (current.hasPermission) return
        val showRationale = runCatching { Shizuku.shouldShowRequestPermissionRationale() }
            .getOrDefault(false)
        if (showRationale) {
            _state.update {
                it.copy(errorMessage = "Grant Killibre permission inside the Shizuku app.")
            }
        }
        runCatching {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
        }.onFailure { t ->
            _state.update { it.copy(errorMessage = t.message) }
        }
    }

    fun openShizukuApp(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun exec(cmd: Array<String>): ShellExecResult = withContext(Dispatchers.IO) {
        if (!ShellUserService.isCommandAllowlisted(cmd.toList())) {
            return@withContext ShellExecResult(-1, "", "Command rejected by Killibre allowlist.")
        }

        val service = getOrBindUserService() ?: return@withContext ShellExecResult(
            exitCode = -1,
            stdout = "",
            stderr = "Failed to bind Shizuku UserService."
        )

        val firstAttempt = invokeService(service, cmd)
        if (firstAttempt != null) return@withContext firstAttempt

        // Retry once after rebinding if the binder died between calls.
        synchronized(serviceLock) {
            userService = null
        }
        val rebound = getOrBindUserService() ?: return@withContext ShellExecResult(
            exitCode = -1,
            stdout = "",
            stderr = "Shizuku UserService disconnected."
        )
        invokeService(rebound, cmd) ?: ShellExecResult(
            exitCode = -1,
            stdout = "",
            stderr = "Shizuku UserService failed after rebind."
        )
    }

    private fun invokeService(service: IShellUserService, cmd: Array<String>): ShellExecResult? {
        return try {
            val rawJson = service.execCommand(cmd)
            val json = JSONObject(rawJson)
            ShellExecResult(
                exitCode = json.optInt("exitCode", -1),
                stdout = json.optString("stdout", ""),
                stderr = json.optString("stderr", "")
            )
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun getOrBindUserService(): IShellUserService? = bindMutex.withLock {
        val existing = synchronized(serviceLock) { userService }
        if (existing != null && runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)) {
            return@withLock existing
        }
        refreshState()
        if (!_state.value.isReady) return@withLock null

        val deferred = CompletableDeferred<IShellUserService?>()
        synchronized(serviceLock) {
            pendingBindDeferred = deferred
        }

        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (t: Throwable) {
            synchronized(serviceLock) {
                if (pendingBindDeferred === deferred) {
                    pendingBindDeferred = null
                }
            }
            _state.update { it.copy(errorMessage = t.message) }
            return@withLock null
        }

        val bound = withTimeoutOrNull(BIND_TIMEOUT_MS) {
            deferred.await()
        }
        if (bound == null) {
            synchronized(serviceLock) {
                if (pendingBindDeferred === deferred) {
                    pendingBindDeferred = null
                }
            }
        }
        bound
    }

    private fun isShizukuAppInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun dispose() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        runCatching {
            if (_state.value.isBinderAlive) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
        }
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE_SHIZUKU = 4091
        private const val BIND_TIMEOUT_MS = 5_000L
    }
}
