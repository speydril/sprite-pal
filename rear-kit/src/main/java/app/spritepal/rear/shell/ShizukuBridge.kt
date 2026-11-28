package app.spritepal.rear.shell

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.DeadObjectException
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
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
    private const val ACTION_REQUEST_BINDER = "rikka.shizuku.intent.action.REQUEST_BINDER"
    private const val EXTRA_REQUEST_DATA = "data"
    private const val KEY_REQUEST_BINDER = "binder"
    private const val TRANSACTION_BINDER = 1

    /** Invoked (main thread) when Shizuku comes up or permission is granted. */
    @Volatile var onAvailable: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var binder: CompletableDeferred<IRearService> = CompletableDeferred()
    private var args: Shizuku.UserServiceArgs? = null
    private var bindRequested = false
    private var listenersAdded = false
    private val askPacer = BinderAskPacer()
    private var askReply: BinderReply? = null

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

    /** Somebody wants the panel now (an explicit start, an unlock): ask for Shizuku soon and often. */
    fun noteInterest() = askPacer.interest(SystemClock.elapsedRealtime())

    /**
     * Asks the Shizuku app for its server, unless connected or asked recently ([BinderAskPacer]).
     * The answer arrives like any other connection: through [onAvailable].
     *
     * Needed because the server does not reliably announce itself to a client that is already
     * running. It hands out its binder when a client's process starts or an activity of it
     * comes to the front; the announcement to all clients at server start did not arrive on the
     * Xiaomi 18 Pro (Android 17, Shizuku 13.6). The panel's service is up from boot, long before
     * anyone restarts Shizuku, so without this the panel stayed off after every reboot until
     * the app was opened once. The request is the one Shizuku's own `rish` shell makes: a
     * broadcast carrying a binder that the Shizuku app calls back with the server's.
     */
    fun askForBinder(context: Context) {
        addListeners()
        if (isRunning() || !askPacer.due(SystemClock.elapsedRealtime())) return
        val app = context.applicationContext ?: context
        val reply = synchronized(lock) { askReply ?: BinderReply(app).also { askReply = it } }
        val intent = Intent(ACTION_REQUEST_BINDER)
            .setPackage(SHIZUKU_PACKAGE)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(EXTRA_REQUEST_DATA, Bundle().apply { putBinder(KEY_REQUEST_BINDER, reply) })
        runCatching { app.sendBroadcast(intent) }.onFailure { Log.w(TAG, "asking for the binder failed", it) }
    }

    /** What the Shizuku app calls back on: transaction 1 carrying the server's binder, or null. */
    private class BinderReply(private val context: Context) : Binder() {
        @SuppressLint("RestrictedApi") // the entry point Shizuku's own provider hands a binder to
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != TRANSACTION_BINDER) return super.onTransact(code, data, reply, flags)
            // Only the Shizuku app was sent this object; make sure it is the one answering.
            val shizukuUid = runCatching { context.packageManager.getPackageUid(SHIZUKU_PACKAGE, 0) }.getOrNull()
            if (shizukuUid == null || getCallingUid() != shizukuUid) return true
            val server = runCatching { data.readStrongBinder() }.getOrNull()
            if (server == null || !server.pingBinder()) return true // Shizuku is not running (yet)
            Log.i(TAG, "binder received on request")
            runCatching { Shizuku.onBinderReceived(server, context.packageName) }
                .onFailure { Log.w(TAG, "the requested binder was not accepted", it) }
            return true
        }
    }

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

    /** Start hearing about Shizuku coming and going ([onAvailable]); cheap to call again. */
    fun listen() = addListeners()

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
