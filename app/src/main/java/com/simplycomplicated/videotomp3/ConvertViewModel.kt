package com.simplycomplicated.videotomp3

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val OUTPUT_FOLDER = "Music/Video to MP3"
val BITRATES = listOf(128, 192, 256, 320)

sealed interface JobState {
    data object Waiting : JobState
    data class Converting(val progress: Float) : JobState
    data class Done(val output: Uri, val fileName: String) : JobState
    data class Failed(val reason: String) : JobState
    data object Cancelled : JobState
}

class ConvertJob(val id: Long, val input: Uri, val name: String) {
    var state = mutableStateOf<JobState>(JobState.Waiting)
}

class ConvertViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val jobs = mutableStateListOf<ConvertJob>()
    val bitrate = mutableStateOf(prefs.getInt("bitrate", 192))
    val running = mutableStateOf(false)

    private var worker: Job? = null
    private var nextId = 0L

    fun setBitrate(kbps: Int) {
        bitrate.value = kbps
        prefs.edit().putInt("bitrate", kbps).apply()
    }

    fun add(uris: List<Uri>) {
        val ctx = getApplication<Application>()
        uris.distinct().forEach { jobs.add(ConvertJob(nextId++, it, displayName(ctx, it))) }
        startWorker()
    }

    fun cancelAll() {
        worker?.cancel()
        jobs.forEach { if (it.state.value is JobState.Waiting) it.state.value = JobState.Cancelled }
    }

    fun clearFinished() {
        jobs.removeAll { it.state.value !is JobState.Waiting && it.state.value !is JobState.Converting }
    }

    private fun startWorker() {
        if (worker?.isActive == true) return
        worker = viewModelScope.launch {
            running.value = true
            try {
                while (true) {
                    val job = jobs.firstOrNull { it.state.value is JobState.Waiting } ?: break
                    process(job)
                }
            } finally {
                running.value = false
            }
        }
    }

    private suspend fun process(job: ConvertJob) {
        val ctx = getApplication<Application>()
        val resolver = ctx.contentResolver
        val baseName = job.name.substringBeforeLast('.').ifBlank { "audio" }
        val fileName = "$baseName.mp3"
        job.state.value = JobState.Converting(0f)

        var outUri: Uri? = null
        try {
            withContext(Dispatchers.IO) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.TITLE, baseName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, OUTPUT_FOLDER)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Couldn't create the output file")
                outUri = uri
                resolver.openOutputStream(uri)!!.buffered(256 * 1024).use { out ->
                    convertToMp3(ctx, job.input, out, bitrate.value) { p ->
                        job.state.value = JobState.Converting(p)
                    }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            }
            val savedName = queryName(ctx, outUri!!) ?: fileName
            job.state.value = JobState.Done(outUri!!, savedName)
        } catch (e: CancellationException) {
            outUri?.let { runCatching { resolver.delete(it, null, null) } }
            job.state.value = JobState.Cancelled
            throw e
        } catch (e: Throwable) {
            outUri?.let { runCatching { resolver.delete(it, null, null) } }
            job.state.value = JobState.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
}

private fun queryName(ctx: Context, uri: Uri): String? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()

private fun displayName(ctx: Context, uri: Uri): String = runCatching {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "video"
