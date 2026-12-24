package com.l0gic0l.larder.ui.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.material3.LoadingIndicator
import coil3.compose.AsyncImage
import com.l0gic0l.larder.data.ScanJob
import com.l0gic0l.larder.ui.theme.corner
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Receipts scanned but not yet added: still being read, or waiting to be checked. */
@Composable
fun QueueBar(jobs: List<ScanJob>, onOpen: (String) -> Unit) {
    if (jobs.isEmpty()) return
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = corner(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            jobs.forEach { j -> JobRow(j, jobs, onOpen) }
        }
    }
}

@Composable
private fun JobRow(j: ScanJob, all: List<ScanJob>, onOpen: (String) -> Unit) {
    val time = Instant.ofEpochMilli(j.createdAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))
    val status = when (j.status) {
        ScanJob.Status.QUEUED -> {
            val ahead = all.count { it.createdAt < j.createdAt && (it.status == ScanJob.Status.QUEUED || it.status == ScanJob.Status.WORKING) }
            if (ahead == 0) "Starting…" else "Waiting · $ahead ahead"
        }
        ScanJob.Status.WORKING -> if (j.aiTotal > 0) "AI ${j.aiDone} of ${j.aiTotal}" else j.step.ifBlank { "Reading" } + "…"
        ScanJob.Status.READY -> if (j.drafts.isEmpty()) "Couldn't find items · tap to check" else "${j.drafts.size} items ready to check"
        ScanJob.Status.FAILED -> "Failed · tap to retry or discard"
    }
    ListItem(
        modifier = Modifier.clickable { onOpen(j.id) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        leadingContent = {
            j.images.firstOrNull()?.let { p ->
                AsyncImage(
                    model = File(p), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small),
                )
            }
        },
        headlineContent = { Text(j.store.ifBlank { "Receipt scanned $time" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(status, maxLines = 1) },
        trailingContent = {
            when (j.status) {
                ScanJob.Status.QUEUED, ScanJob.Status.WORKING -> LoadingIndicator(Modifier.size(28.dp))
                ScanJob.Status.FAILED -> Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                ScanJob.Status.READY -> Icon(Icons.Filled.ChevronRight, null)
            }
        },
    )
}
