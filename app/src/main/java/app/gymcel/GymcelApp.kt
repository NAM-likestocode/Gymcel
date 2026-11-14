package app.gymcel

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.gymcel.data.Store
import app.gymcel.domain.Logic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class GymcelApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var store: Store
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(File(filesDir, "gymcel"), scope)
        RestAlarm.createChannel(this)
        RestAlarm.sync(this, store.state)

        // Time-driven transitions (rest timer done → dismissed). Cheap no-op when nothing changes.
        scope.launch {
            var lastRest = store.state.session.rest
            while (true) {
                store.dispatch { Logic.tick(it, System.currentTimeMillis()) }
                val rest = store.state.session.rest
                if (rest != lastRest) {
                    if (rest?.done == true && lastRest?.done != true && isForeground()) RestAlarm.buzz(this@GymcelApp)
                    RestAlarm.sync(this@GymcelApp, store.state)
                    lastRest = rest
                }
                delay(250)
            }
        }

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = RestAlarm.dismiss(this@GymcelApp)

            override fun onStop(owner: LifecycleOwner) {
                // Going to the background is the last reliable moment before the process may be killed.
                store.flush()
                RestAlarm.sync(this@GymcelApp, store.state)
            }
        })
    }

    fun isForeground() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
}
