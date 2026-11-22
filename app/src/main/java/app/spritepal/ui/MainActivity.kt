package app.spritepal.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.spritepal.rear.RearController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Front-screen app: setup, creature picker, settings, diagnostics. */
class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Denied for good (or twice): the system no longer shows the dialog, so open the
        // app's notification settings instead.
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            openSettings(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
            )
        }
        vm.refreshStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // The keyboard shrinks the list (imePadding) instead of panning the whole window,
        // which would push the title and preview off the top while searching.
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val host = HostActions(
            setup = SetupActions(
                getShizuku = ::openShizukuDownload,
                requestShizuku = { RearController.requestShizukuPermission(this) },
                requestNotifications = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                openBatterySettings = ::openBatterySettings,
                moveXiaomiApp = vm::moveXiaomiApp,
                openNotificationAccess = { RearController.openNotificationAccessSettings(this) },
            ),
            copyText = ::copyToClipboard,
        )
        setContent { SpritePalTheme { SpritePalApp(vm, host) } }

        // Re-check setup whenever the screen is in front: on return from Shizuku or Settings,
        // and every couple of seconds so a Shizuku grant or start ticks off without a restart.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    vm.refreshStatus()
                    delay(STATUS_POLL_MS)
                }
            }
        }
    }

    private fun openShizukuDownload() {
        val store = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE"))
        if (!tryStart(store)) tryStart(Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_WEB)))
    }

    /**
     * The direct "allow unrestricted" dialog needs a permission this app does not declare, so
     * open the app's own settings page (battery lives there on HyperOS and stock Android),
     * falling back to the system-wide optimisation list.
     */
    private fun openBatterySettings() {
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        if (!tryStart(details)) openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun openSettings(intent: Intent) {
        if (!tryStart(intent)) tryStart(Intent(Settings.ACTION_SETTINGS))
    }

    private fun tryStart(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun copyToClipboard(text: String) {
        getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Sprite Pal diagnostics", text))
    }

    private companion object {
        const val STATUS_POLL_MS = 2_000L
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_WEB = "https://shizuku.rikka.app/download/"
    }
}
