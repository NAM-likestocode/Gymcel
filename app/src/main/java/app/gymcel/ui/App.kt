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
        if (s.ui.chooser) ChooserSheet(s, d)
        if (s.ui.sheet != null) LibrarySheet(s, d)
        if (s.ui.exForm != null) ExerciseFormSheet(s, d)
        if (s.ui.share != null) ShareSheet(s, d)
        if (s.ui.importing != null) ImportSheet(s, d)
        if (s.ui.confirm != null) ConfirmDialog(s, d)
        Drawer(s, d)
    }
}
