package dev.flux.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.flux.app.data.db.FluxDatabase
import dev.flux.app.data.db.RoomDownloadRepository
import dev.flux.app.data.db.RoomProfileStore
import dev.flux.app.data.settings.FluxSettings
import dev.flux.app.data.settings.SettingsRepository
import dev.flux.app.data.storage.MediaStorePublisher
import dev.flux.app.service.FluxDownloadService
import dev.flux.engine.adaptive.FluxAdaptive
import dev.flux.engine.controller.EngineConfig
import dev.flux.engine.controller.FluxController
import dev.flux.engine.learn.FluxLearn
import dev.flux.engine.model.NetworkCategory
import dev.flux.engine.recovery.FluxRecovery
import dev.flux.engine.resolve.FluxResolve
import dev.flux.engine.scheduler.FluxScheduler
import dev.flux.engine.storage.FluxBufferPool
import dev.flux.engine.transport.OkHttpTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

class FluxApplication : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: FluxDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var transport: OkHttpTransport
        private set
    lateinit var learn: FluxLearn
        private set
    lateinit var controller: FluxController
        private set

    @Volatile
    private var latestSettings: FluxSettings = FluxSettings()

    override fun onCreate() {
        super.onCreate()
        FluxDownloadService.ensureChannel(this)

        database = FluxDatabase.build(this)
        settingsRepository = SettingsRepository(this)
        val dao = database.downloadDao()
        val repository = RoomDownloadRepository(dao)
        learn = FluxLearn(RoomProfileStore(dao))
        transport = OkHttpTransport()

        val publisher = MediaStorePublisher(this) { latestSettings.customDestinationUri }
        val tempDir = File(filesDir, "flux_temp")

        controller = FluxController(
            tempDirectory = tempDir,
            transport = transport,
            resolve = FluxResolve(transport),
            scheduler = FluxScheduler(
                transport = transport,
                bufferPool = FluxBufferPool(),
                adaptive = FluxAdaptive()
            ),
            repository = repository,
            recovery = FluxRecovery(),
            learn = learn,
            publisher = publisher,
            scope = appScope
        )

        appScope.launch {
            controller.restoreFromPersistence()
        }

        appScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                latestSettings = settings
                controller.updateConfig(
                    EngineConfig(
                        adaptiveMode = settings.adaptiveMode,
                        maxSimultaneousDownloads = settings.maxSimultaneousDownloads,
                        wifiOnly = settings.wifiOnly,
                        globalSpeedLimitBps = settings.globalSpeedLimitBps,
                        autoRetry = settings.autoRetry,
                        learningEnabled = settings.learningEnabled,
                        networkCategoryProvider = ::detectNetworkCategory,
                        isWifiConnectedProvider = ::isWifiConnected
                    )
                )
            }
        }
    }

    private fun detectNetworkCategory(): NetworkCategory {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return NetworkCategory.UNKNOWN)
            ?: return NetworkCategory.UNKNOWN
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkCategory.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkCategory.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkCategory.CELLULAR
            else -> NetworkCategory.UNKNOWN
        }
    }

    private fun isWifiConnected(): Boolean {
        val cat = detectNetworkCategory()
        return cat == NetworkCategory.WIFI || cat == NetworkCategory.ETHERNET
    }
}
