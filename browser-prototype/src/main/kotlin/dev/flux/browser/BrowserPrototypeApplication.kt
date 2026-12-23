package dev.flux.browser

import android.app.Application
import dev.flux.browser.core.BrowserDownloadBridge
import dev.flux.browser.core.FluxEngineDownloadBridge
import dev.flux.browser.data.PrototypeFilePublisher
import dev.flux.engine.controller.EngineConfig
import dev.flux.engine.controller.FluxController
import dev.flux.engine.recovery.InMemoryDownloadRepository
import dev.flux.engine.resolve.FluxResolve
import dev.flux.engine.scheduler.FluxScheduler
import dev.flux.engine.transport.OkHttpTransport
import java.io.File

/**
 * Manual DI container wiring the standalone 5-tab browser prototype directly to :engine's
 * OkHttp-based FluxController without pulling Room or DataStore into the prototype.
 */
class BrowserPrototypeApplication : Application() {

    lateinit var transport: OkHttpTransport
        private set

    lateinit var controller: FluxController
        private set

    lateinit var downloadBridge: BrowserDownloadBridge
        private set

    override fun onCreate() {
        super.onCreate()
        transport = OkHttpTransport()
        val resolve = FluxResolve(transport)
        val scheduler = FluxScheduler(transport)
        val tempDir = File(cacheDir, "flux_proto_parts").apply { mkdirs() }
        val publisher = PrototypeFilePublisher(this)

        controller = FluxController(
            tempDirectory = tempDir,
            transport = transport,
            resolve = resolve,
            scheduler = scheduler,
            repository = InMemoryDownloadRepository(),
            publisher = publisher
        ).also {
            it.updateConfig(
                EngineConfig(
                    maxSimultaneousDownloads = 2,
                    autoRetry = true,
                    learningEnabled = false
                )
            )
        }

        downloadBridge = FluxEngineDownloadBridge(controller)
    }

    override fun onTerminate() {
        transport.close()
        super.onTerminate()
    }
}
