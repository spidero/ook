package pl.biesforge.sluchacz

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import pl.biesforge.sluchacz.data.ProgressRepository
import pl.biesforge.sluchacz.data.SourceRepository

class App : Application() {
    lateinit var sourceRepo: SourceRepository
        private set
    lateinit var progressRepo: ProgressRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        sourceRepo = SourceRepository(this)
        progressRepo = ProgressRepository(this)
    }

    companion object {
        lateinit var instance: App
            private set
        val sources: SourceRepository get() = instance.sourceRepo
        val progress: ProgressRepository get() = instance.progressRepo
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
