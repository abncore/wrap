package com.abaan.wrap

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.abaan.wrap.reminders.BudgetNotifications
import com.abaan.wrap.reminders.ReminderNotifications
import com.abaan.wrap.shared.data.SettingsRepository
import com.abaan.wrap.shared.security.AppLockRules
import com.abaan.wrap.ui.WrapApp
import com.abaan.wrap.ui.settings.NightShoot
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.abaan.wrap.ui.theme.WrapTheme
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

// FragmentActivity (a ComponentActivity) because the system unlock prompt needs one.
class MainActivity : FragmentActivity() {
    private val settings: SettingsRepository by inject()
    private val nightShoot: NightShoot by inject()

    /** Job to open, set when the app is launched from a reminder notification. */
    private val pendingJobId = mutableStateOf<Long?>(null)

    /** True when launched from a budget alert, which opens the Money tab. */
    private val pendingOpenMoney = mutableStateOf(false)

    /** Null until settings have loaded, so nothing private shows before we know whether to lock. */
    private var lockEnabled: Boolean? = null
    private val locked = mutableStateOf(false)
    private val ready = mutableStateOf(false)
    private var leftAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            pendingJobId.value = intent.jobId()
            pendingOpenMoney.value = intent.opensMoney()
        }
        // Rotating the screen doesn't lock an app that was already unlocked, but coming back after
        // Android closed the app in the background does.
        val unlockedAt = savedInstanceState?.getLong(KEY_UNLOCKED_AT, -1L)?.takeIf { it >= 0 }
        lifecycleScope.launch {
            settings.observeSettings().collect { appSettings ->
                val first = lockEnabled == null
                lockEnabled = appSettings.appLockEnabled
                hideFromRecents(appSettings.appLockEnabled)
                when {
                    first -> {
                        locked.value = AppLockRules.startsLocked(
                            lockEnabled = appSettings.appLockEnabled,
                            unlockedAt = unlockedAt,
                            now = SystemClock.elapsedRealtime(),
                        )
                        ready.value = true
                    }
                    // Turning the lock on in Settings doesn't lock you out there and then.
                    !appSettings.appLockEnabled -> locked.value = false
                }
            }
        }
        setContent {
            val night by nightShoot.enabled.collectAsState()
            // Night shoot is always dark, so the status bar icons must be light even in light mode.
            LaunchedEffect(night) {
                val style = if (night) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            WrapTheme(nightShoot = night) {
                if (!ready.value) {
                    Surface(Modifier.fillMaxSize()) {}
                    return@WrapTheme
                }
                Box(Modifier.fillMaxSize()) {
                    WrapApp(
                        openJobId = pendingJobId.value.takeUnless { locked.value },
                        onJobOpened = { pendingJobId.value = null },
                        openMoney = pendingOpenMoney.value && !locked.value,
                        onMoneyOpened = { pendingOpenMoney.value = false },
                    )
                    if (locked.value) {
                        LockScreen(onUnlock = ::unlock)
                        LaunchedEffect(Unit) { unlock() }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (AppLockRules.locksOnReturn(lockEnabled == true, leftAt, SystemClock.elapsedRealtime())) {
            locked.value = true
        }
    }

    override fun onStop() {
        super.onStop()
        leftAt = SystemClock.elapsedRealtime()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(KEY_UNLOCKED_AT, if (locked.value) -1L else SystemClock.elapsedRealtime())
    }

    /**
     * With the lock on, the app switcher shows a blank card instead of a picture of your money.
     * Before Android 13 the only way is to block screenshots of the app too.
     */
    private fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.jobId()?.let { pendingJobId.value = it }
        if (intent.opensMoney()) pendingOpenMoney.value = true
    }

    private fun unlock() {
        AppLock.prompt(this) { locked.value = false }
    }

    private fun Intent.opensMoney(): Boolean = getBooleanExtra(BudgetNotifications.EXTRA_OPEN_MONEY, false)

    private fun Intent.jobId(): Long? =
        getLongExtra(ReminderNotifications.EXTRA_JOB_ID, 0L).takeIf { it != 0L }

    private companion object {
        const val KEY_UNLOCKED_AT = "unlocked_at"
    }
}
