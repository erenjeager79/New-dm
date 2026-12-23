package dev.flux.browser.core

import dev.flux.engine.controller.FluxController
import dev.flux.engine.model.DownloadTask
import kotlinx.coroutines.flow.Flow

/**
 * Clean handoff contract decoupling the 5-tab browser UI from the underlying download engine.
 * Implemented by [FluxEngineDownloadBridge] in the prototype; can be swapped to :app's
 * service-backed FluxViewModel later with zero browser UI changes.
 */
interface BrowserDownloadBridge {
    val tasks: Flow<List<DownloadTask>>
    suspend fun enqueue(request: BrowserDownloadRequest, includeHeaders: Boolean): DownloadTask
    suspend fun pause(taskId: String)
    suspend fun resume(taskId: String)
    suspend fun cancel(taskId: String)
    suspend fun remove(taskId: String)
}

class FluxEngineDownloadBridge(
    private val controller: FluxController
) : BrowserDownloadBridge {

    override val tasks: Flow<List<DownloadTask>> = controller.observeAll()

    override suspend fun enqueue(
        request: BrowserDownloadRequest,
        includeHeaders: Boolean
    ): DownloadTask {
        val headers = if (includeHeaders) request.toForwardedHeaders() else emptyMap()
        return controller.enqueue(
            rawUrl = request.url,
            requestHeaders = headers,
            suggestedFileName = request.suggestedFileName
        )
    }

    override suspend fun pause(taskId: String) = controller.pause(taskId)
    override suspend fun resume(taskId: String) = controller.resume(taskId)
    override suspend fun cancel(taskId: String) = controller.cancel(taskId, deletePartial = true)
    override suspend fun remove(taskId: String) = controller.removeRecord(taskId, deleteTempFile = true)
}
