package app.gymcel

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.gymcel.domain.Logic
import app.gymcel.domain.Screen
import app.gymcel.ui.GymcelRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val store = (application as GymcelApp).store
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            // Ask for notification permission the first time a workout runs, so rest alarms can reach a locked phone.
            var asked by rememberSaveable { mutableStateOf(false) }
            val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            val active = store.state.session.screen == Screen.ACTIVE
            LaunchedEffect(active) {
                if (active && !asked && Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    asked = true
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            GymcelRoot(store, onExit = { moveTaskToBack(true) })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** A routine message shared to Gymcel from a chat app opens the import preview. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        setIntent(Intent(this, MainActivity::class.java)) // don't re-import on recreation
        (application as GymcelApp).store.dispatch { Logic.openImport(it, text.ifBlank { " " }) }
    }

    override fun onPause() {
        super.onPause()
        (application as GymcelApp).store.flush()
    }
}
