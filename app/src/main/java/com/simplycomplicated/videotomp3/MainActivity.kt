package com.simplycomplicated.videotomp3

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: ConvertViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            val dark = isSystemInDarkTheme()
            val ctx = LocalContext.current
            val colors = if (Build.VERSION.SDK_INT >= 31) {
                if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            } else if (dark) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) { App(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        intent ?: return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.streamUri())
            Intent.ACTION_SEND_MULTIPLE -> intent.streamUris()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) vm.add(uris)
    }

    fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Suppress("DEPRECATION")
private fun Intent.streamUri(): Uri? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    else getParcelableExtra(Intent.EXTRA_STREAM)

@Suppress("DEPRECATION")
private fun Intent.streamUris(): List<Uri> =
    (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
    else getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(vm: ConvertViewModel) {
    val ctx = LocalContext.current
    val running by vm.running
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.add(uris)
    }

    DisposableEffect(running) {
        (ctx as? MainActivity)?.keepScreenOn(running)
        onDispose { }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Video to MP3", fontWeight = FontWeight.SemiBold) }) },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .padding(horizontal = 16.dp)
                .fillMaxSize()
        ) {
            Text("Quality", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BITRATES.forEach { kbps ->
                    FilterChip(
                        selected = vm.bitrate.value == kbps,
                        onClick = { vm.setBitrate(kbps) },
                        enabled = !running,
                        label = { Text("$kbps kbps") },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { picker.launch(arrayOf("video/*")) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) { Text("Choose videos", style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(6.dp))
            Text(
                "MP3s are saved to $OUTPUT_FOLDER. You can also Share a video from Gallery to this app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (vm.jobs.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Files", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (running) TextButton(onClick = vm::cancelAll) { Text("Cancel") }
                    else TextButton(onClick = vm::clearFinished) { Text("Clear") }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(vm.jobs, key = { it.id }) { job -> JobCard(job) }
            }
        }
    }
}

@Composable
private fun JobCard(job: ConvertJob) {
    val ctx = LocalContext.current
    val state by job.state
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(job.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            when (val s = state) {
                JobState.Waiting -> Text("Waiting…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                is JobState.Converting -> {
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text("Converting… ${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                }
                is JobState.Done -> {
                    Text("Saved as ${s.fileName}", color = MaterialTheme.colorScheme.primary)
                    Row {
                        TextButton(onClick = {
                            val i = Intent(Intent.ACTION_VIEW).setDataAndType(s.output, "audio/mpeg")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            runCatching { ctx.startActivity(i) }
                        }) { Text("Play") }
                        TextButton(onClick = {
                            val i = Intent(Intent.ACTION_SEND).setType("audio/mpeg")
                                .putExtra(Intent.EXTRA_STREAM, s.output)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(i, "Share MP3"))
                        }) { Text("Share") }
                    }
                }
                is JobState.Failed -> Text("Failed: ${s.reason}", color = MaterialTheme.colorScheme.error)
                JobState.Cancelled -> Text("Cancelled", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
