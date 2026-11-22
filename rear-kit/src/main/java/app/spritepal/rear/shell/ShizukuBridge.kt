package app.spritepal.rear.shell

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Main-process side of Shizuku: availability, permission, and the bound [RearUserService].
 *
 * Shizuku missing or stopped is the normal first-run state (and the normal state after every
 * reboot until the user restarts it), so nothing here throws; [call] returns a failed Result.
 */
internal object ShizukuBridge {
    private const val TAG = "SpritePal/Shizuku"
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val PERMISSION_REQUEST = 4711
    private const val BIND_TIMEOUT_MS = 10_000L

    /** Invoked (main thread) when Shizuku comes up or permission is granted. */
    @Volatile var onAvailable: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var binder: CompletableDeferred<IRearService> = CompletableDeferred()
    private var args: Shizuku.UserServiceArgs? = null
    private var bindRequested = false
    private var listenersAdded = false

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun isRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun isGranted(): Boolean = isRunning() && runCatching {
        !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /** Shows Shizuku's permission dialog. False if Shizuku is not running (nothing to ask). */
    fun requestPermission(): Boolean {
        addListeners()
        if (!isRunning()) return false
        if (isGranted()) return true
        return runCatching { Shizuku.requestPermission(PERMISSION_REQUEST); true }.getOrDefault(false)
    }

    /** Runs [block] against the shell service, binding first and waiting for it if needed. */
    suspend fun <T> call(context: Context, block: (IRearService) -> T): Result<T> {
        addListeners()
        if (!isRunning()) return Result.failure(IllegalStateException("Shizuku is not running"))
        if (!isGranted()) return Result.failure(IllegalStateException("Shizuku permission not granted"))
        val pending = synchronized(lock) { binder }
        ensureBound(context.applicationContext)
        val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { pending.await() }
        if (service == null) {
            synchronized(lock) { bindRequested = false } // let the next call try binding again
            return Result.failure(IllegalStateException("Shizuku user service did not connect"))
        }
        return withContext(Dispatchers.IO) {
            try {
                Result.success(block(service))
            } catch (e: Exception) {
                Log.w(TAG, "user service call failed", e)
                if (e is DeadObjectException) reset()
                Result.failure(e)
            }
        }
    }

    fun unbind() {
        val a = synchronized(lock) { args.also { bindRequested = false } } ?: return
        main.post { runCatching { Shizuku.unbindUserService(a, connection, true) } }
        reset()
    }

    private fun ensureBound(context: Context) {
        synchronized(lock) {
            if (bindRequested) return
            bindRequested = true
        }
        main.post {
            try {
                val a = args ?: userServiceArgs(context).also { args = it }
                Shizuku.bindUserService(a, connection)
            } catch (e: Exception) {
                Log.w(TAG, "bindUserService failed", e)
                synchronized(lock) { bindRequested = false }
            }
        }
    }

    private fun userServiceArgs(context: Context): Shizuku.UserServiceArgs {
        // A new APK must never talk to a shell service still running old code: key the version
        // to the install time, which changes on every update and is stable otherwise.
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val versionCode = info?.longVersionCode?.toInt() ?: 0
        val installed = info?.lastUpdateTime ?: 0L
        val version = versionCode * 31 + (installed / 1000L % 100_000_000L).toInt()
        return Shizuku.UserServiceArgs(ComponentName(context.packageName, RearUserService::class.java.name))
            .daemon(false)
            .processNameSuffix("rear_shell") // not "rear": that is the activity process name
            .debuggable(false)
            .version(version)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null || !service.pingBinder()) {
                Log.w(TAG, "user service connected with a dead binder")
                return
            }
            Log.i(TAG, "user service connected")
            val d = synchronized(lock) { binder }
            d.complete(IRearService.Stub.asInterface(service))
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            Log.i(TAG, "user service disconnected")
            reset()
        }
    }

    private fun reset() {
        synchronized(lock) {
            if (binder.isCompleted) binder = CompletableDeferred()
            bindRequested = false
        }
    }

    private fun addListeners() {
        synchronized(lock) {
            if (listenersAdded) return
            listenersAdded = true
        }
        Shizuku.addBinderReceivedListenerSticky { onAvailable?.invoke() }
        Shizuku.addBinderDeadListener { reset() }
        Shizuku.addRequestPermissionResultListener { code, result ->
            if (code == PERMISSION_REQUEST && result == PackageManager.PERMISSION_GRANTED) onAvailable?.invoke()
        }
    }
}
