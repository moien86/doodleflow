package com.doodleflow

import android.app.Application
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.domain.usecase.AppStartup
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class DoodleFlowApplication : Application() {
    @Inject lateinit var startup: AppStartup
    @Inject lateinit var usage: UsageRepository

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            startup.run()
            usage.sync()
        }
    }
}
