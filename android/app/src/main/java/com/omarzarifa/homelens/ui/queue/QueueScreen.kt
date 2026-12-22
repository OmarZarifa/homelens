package com.omarzarifa.homelens.ui.queue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.local.PendingUploadEntity
import com.omarzarifa.homelens.data.local.UploadStatus
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import com.omarzarifa.homelens.worker.UploadScheduler
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun QueueScreen(repository: HomeLensRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uploads by repository.uploadsFlow.collectAsState(initial = emptyList())
    val prefs by repository.appPreferencesFlow.collectAsState(initial = AppPreferences())

    val pendingItems = uploads.filter { it.status != UploadStatus.UPLOADED }
    val uploadedItems = uploads.filter { it.status == UploadStatus.UPLOADED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "طابور الرفع (${pendingItems.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pendingItems.isNotEmpty()) {
                    Button(onClick = { UploadScheduler.enqueueImmediate(context, prefs.wifiOnly) }) {
                        Text("رفع الآن")
                    }
                }
                if (uploadedItems.isNotEmpty()) {
                    OutlinedButton(onClick = { scope.launch { repository.clearUploadedHistory() } }) {
                        Text("مسح السجل")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (uploads.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "لا توجد صور في الطابور أو السجل بعد.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(uploads, key = { it.id }) { item ->
                    UploadItemCard(item)
                }
            }
        }
    }
}

@Composable
private fun UploadItemCard(item: PendingUploadEntity) {
    val sizeMb = String.format(Locale.US, "%.2f MB", item.fileSize / (1024.0 * 1024.0))
    val (statusLabel, statusColor) = when (item.status) {
        UploadStatus.UPLOADED -> "تم الرفع والحذف بأمان ✓" to MaterialTheme.colorScheme.secondary
        UploadStatus.UPLOADING -> "جاري الرفع..." to MaterialTheme.colorScheme.primary
        UploadStatus.FAILED -> "بانتظار إعادة المحاولة" to MaterialTheme.colorScheme.tertiary
        else -> "في الانتظار" to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${item.category} · $sizeMb",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = statusLabel,
                    color = statusColor,
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            Text(
                text = item.storedPathOnServer ?: item.originalFilename,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = "SHA-256: ${item.sha256.take(16)}…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            item.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
