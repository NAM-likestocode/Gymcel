package app.gymcel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.gymcel.R
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.LaunchedEffect
import app.gymcel.data.Store
import app.gymcel.domain.Logic
import app.gymcel.domain.Screen

@Composable
fun GymcelRoot(store: Store, onExit: () -> Unit) {
    val s = store.state
    val d: Dispatch = store::dispatch
    val focus = LocalFocusManager.current

    // Leaving a screen must not leave a focused field (and its keyboard) behind.
    LaunchedEffect(s.session.screen, s.ui.sheet != null, s.ui.confirm != null, s.ui.exForm != null) { focus.clearFocus() }

    BackHandler {
        val next = Logic.back(store.state)
        if (next == null) onExit() else store.dispatch { Logic.back(it) ?: it }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(0f to C.bgTop, 0.4f to C.bg, 1f to C.bg))
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Box(Modifier.weight(1f)) {
                when (s.session.screen) {
                    Screen.HOME -> HomeScreen(s, d)
                    Screen.ROUTINES -> RoutinesScreen(s, d)
                    Screen.EXERCISES -> ExercisesScreen(s, d)
                    Screen.HISTORY -> HistoryScreen(s, d)
                    Screen.PROFILE -> ProfileScreen(s, d)
                    Screen.HIST_DETAIL -> HistDetailScreen(s, d)
                    Screen.EDIT -> EditScreen(s, d)
                    Screen.ACTIVE -> ActiveScreen(s, d)
                    Screen.SUMMARY -> SummaryScreen(s, d)
                }
            }
        }
        ToastBar(s, d)
        if (s.ui.chooser) ChooserSheet(s, d)
        if (s.ui.sheet != null) LibrarySheet(s, d)
        if (s.ui.exForm != null) ExerciseFormSheet(s, d)
        if (s.ui.share != null) ShareSheet(s, d)
        if (s.ui.importing != null) ImportSheet(s, d)
        if (s.ui.confirm != null) ConfirmDialog(s, d)
        Drawer(s, d)
    }
}

/** Short notice at the top of whatever screen is showing. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.ToastBar(s: app.gymcel.domain.AppState, d: Dispatch) {
    val toast = s.ui.toast ?: return
    LaunchedEffect(toast.id) {
        delay(if (toast.routines) 3200 else 6000)
        d { Logic.clearToast(it, toast.id) }
    }
    Row(
        Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 58.dp).rise(durationMs = 350)
            .shadow(30.dp, R10, ambientColor = Color.Black, spotColor = Color.Black)
            .fillMaxWidth().background(C.tint, R10).border(line(C.accentDeep), R10).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Ph(R.drawable.ph_check_circle_fill, 18.dp, C.accent2)
        Text(toast.text, Modifier.weight(1f), style = ts(14, C.accent4))
        if (toast.routines) Tap({ d { Logic.go(it, Screen.ROUTINES) } }, Modifier.height(30.dp), RoundedCornerShape(6.dp), pressed = C.tintPress) {
            Text("View", Modifier.padding(horizontal = 10.dp), style = ts(13, C.accent3, W5))
        }
    }
}
