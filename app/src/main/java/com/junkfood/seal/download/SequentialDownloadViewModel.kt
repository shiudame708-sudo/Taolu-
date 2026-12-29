/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal.download

import android.content.Context
import androidx.lifecycle.ViewModel
import com.junkfood.seal.DownloadService
import kotlinx.coroutines.flow.StateFlow

class SequentialDownloadViewModel : ViewModel() {

    val activeJob: StateFlow<SequentialDownloadEngine.JobItem?> =
        SequentialDownloadEngine.activeJob

    val pendingJobs: StateFlow<List<SequentialDownloadEngine.JobItem>> =
        SequentialDownloadEngine.pendingJobs

    fun enqueue(
        context: Context,
        url: String,
        mode: SequentialDownloadEngine.Mode,
        title: String? = null,
        quality: VideoQuality? = null,
        maxQuality: Boolean = false,
    ): SequentialDownloadEngine.JobItem =
        SequentialDownloadEngine.enqueue(
            context = context,
            url = url,
            mode = mode,
            title = title ?: url,
            serviceClass = DownloadService::class.java,
            quality = quality,
            maxQuality = maxQuality,
        )

    fun pauseActive(context: Context) {
        SequentialDownloadEngine.pauseActive(context)
    }

    fun resumeQueue(context: Context) {
        SequentialDownloadEngine.resumeQueue(
            context = context,
            serviceClass = DownloadService::class.java,
        )
    }

    fun cancelAll(context: Context) {
        SequentialDownloadEngine.cancelAll(
            context = context,
            serviceClass = DownloadService::class.java,
        )
    }

    fun resumePartialFiles(context: Context): Int =
        SequentialDownloadEngine.resumePartialFiles(
            context = context,
            serviceClass = DownloadService::class.java,
        )
}
