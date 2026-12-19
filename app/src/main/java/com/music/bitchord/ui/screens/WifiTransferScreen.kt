package com.music.bitchord.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.connect.WifiDropServer
import com.music.bitchord.download.DownloadStore
import com.music.bitchord.ui.components.QrCode
import com.music.bitchord.ui.icons.SfIcons
import java.util.Date

@Composable
fun WifiTransferScreen(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val running by WifiDropServer.running.collectAsStateWithLifecycle()
    val url by WifiDropServer.url.collectAsStateWithLifecycle()
    val receivedCount by WifiDropServer.receivedCount.collectAsStateWithLifecycle()
    val recentDrops by WifiDropServer.recentDrops.collectAsStateWithLifecycle()
    val stagedFiles by WifiDropServer.stagedFiles.collectAsStateWithLifecycle()
    val nearbySenders by WifiDropServer.nearbySenders.collectAsStateWithLifecycle()
    val discovering by WifiDropServer.discovering.collectAsStateWithLifecycle()
    val transferringId by WifiDropServer.transferringId.collectAsStateWithLifecycle()
    val transferProgress by WifiDropServer.transferProgress.collectAsStateWithLifecycle()

    var modeIndex by remember { mutableIntStateOf(0) } // 0 = Receive Files, 1 = Send Files
    var showInAppFilesSheet by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            WifiDropServer.stageOutgoingUris(context, uris)
        }
    }

    LaunchedEffect(Unit) {
        WifiDropServer.refreshReceivedFiles(context)
    }

    DisposableEffect(Unit) {
        onDispose { WifiDropServer.stopDiscovery() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(R.string.wifi_transfer))

        SettingsGroup {
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.wifi_transfer_mode_receive),
                    stringResource(R.string.wifi_transfer_mode_send),
                ),
                selectedIndex = modeIndex,
                onSelect = {
                    modeIndex = it
                    if (it == 0) {
                        WifiDropServer.searchNearby(context)
                    } else {
                        WifiDropServer.stopDiscovery()
                    }
                },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }

        transferProgress?.let { tp ->
            ActiveTransferCard(
                progress = tp,
                canCancel = transferringId != null,
                onCancel = { WifiDropServer.cancelTransfer() },
            )
        }

        if (modeIndex == 0) {
            ReceiveFilesSection(
                context = context,
                running = running,
                url = url,
                receivedCount = receivedCount,
                recentDrops = recentDrops,
                nearbySenders = nearbySenders,
                discovering = discovering,
                transferringId = transferringId,
                transferProgress = transferProgress,
                onShowReceivedFiles = {
                    WifiDropServer.refreshReceivedFiles(context)
                    if (!openReceivedFilesFolder(context)) {
                        showInAppFilesSheet = true
                    }
                },
            )
        } else {
            SendFilesSection(
                running = running,
                url = url,
                stagedFiles = stagedFiles,
                onPickFiles = { filePicker.launch(arrayOf("audio/*")) },
            )
        }

        Spacer(Modifier.height(32.dp))
    }

    if (showInAppFilesSheet) {
        ReceivedFilesBottomSheet(
            context = context,
            entries = recentDrops,
            onDismiss = { showInAppFilesSheet = false },
        )
    }
}

@Composable
private fun ActiveTransferCard(
    progress: WifiDropServer.TransferProgress,
    canCancel: Boolean,
    onCancel: () -> Unit,
) {
    val actionLabel = if (progress.direction == WifiDropServer.TransferDirection.RECEIVE) "Receiving" else "Sending"
    val transferredText = WifiDropServer.formatTransferBytes(progress.bytesTransferred)
    val totalText = if (progress.totalBytes > 0L) {
        WifiDropServer.formatTransferBytes(progress.totalBytes)
    } else {
        "..."
    }
    val speedText = if (progress.bytesPerSec > 0L) {
        " · ${WifiDropServer.formatTransferBytes(progress.bytesPerSec)}/s"
    } else {
        ""
    }
    SettingsGroup(header = if (progress.fileCount > 1) "$actionLabel (${progress.fileIndex}/${progress.fileCount})" else actionLabel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = progress.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (canCancel) {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            }
            if (progress.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = if (progress.totalBytes > 0L) {
                    "$transferredText / $totalText · ${progress.percent}%$speedText"
                } else {
                    "$transferredText transferred$speedText"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (progress.fileCount > 1 && progress.batchTotalBytes > 0L) {
                val batchDone = WifiDropServer.formatTransferBytes(progress.batchTransferredBytes)
                val batchTotal = WifiDropServer.formatTransferBytes(progress.batchTotalBytes)
                Text(
                    text = "Batch: $batchDone / $batchTotal",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReceiveFilesSection(
    context: Context,
    running: Boolean,
    url: String?,
    receivedCount: Int,
    recentDrops: List<WifiDropServer.TransferEntry>,
    nearbySenders: List<WifiDropServer.NearbySender>,
    discovering: Boolean,
    transferringId: String?,
    transferProgress: WifiDropServer.TransferProgress?,
    onShowReceivedFiles: () -> Unit,
) {
    SettingsGroup(footer = stringResource(R.string.wifi_transfer_hint)) {
        SettingsRow(
            icon = SfIcons.Wifi,
            title = if (running) stringResource(R.string.wifi_transfer_running) else stringResource(R.string.wifi_transfer_off),
            subtitle = if (running && url != null) {
                stringResource(R.string.wifi_transfer_running_subtitle, url)
            } else {
                stringResource(R.string.wifi_transfer_subtitle)
            },
            value = if (receivedCount > 0) stringResource(R.string.wifi_transfer_received, receivedCount) else null,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { if (running) WifiDropServer.stop() else WifiDropServer.start(context) },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(if (running) R.string.wifi_transfer_stop else R.string.wifi_transfer_start))
            }
            if (url != null) {
                OutlinedButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("VetroWave Wi-Fi Drop", url))
                        Toast.makeText(context, url, Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text(stringResource(android.R.string.copy))
                }
            }
        }
        if (running && url != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                QrCode(content = url, size = 168.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = url,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    SettingsGroup(header = stringResource(R.string.wifi_transfer_nearby_title)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { WifiDropServer.searchNearby(context) },
                enabled = !discovering,
                modifier = Modifier.weight(1f),
            ) {
                if (discovering) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.wifi_transfer_searching))
                } else {
                    Text(stringResource(R.string.wifi_transfer_search_network))
                }
            }
        }
        if (nearbySenders.isEmpty() && !discovering) {
            Text(
                text = stringResource(R.string.wifi_transfer_no_senders),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            )
        }
        nearbySenders.forEachIndexed { idx, sender ->
            if (idx > 0) RowDivider()
            val senderTotalSize = WifiDropServer.formatTransferBytes(sender.files.sumOf { it.sizeBytes.coerceAtLeast(0L) })
            SettingsRow(
                icon = SfIcons.Wifi,
                title = sender.deviceName,
                subtitle = "${sender.files.size} tracks ($senderTotalSize) · ${sender.baseUrl}",
                trailing = {
                    Button(
                        onClick = {
                            WifiDropServer.pullAllFromSender(context, sender) { saved, total ->
                                Toast.makeText(
                                    context,
                                    "Saved $saved/$total tracks to Music/VetroWave",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        enabled = transferringId == null,
                    ) {
                        Text(stringResource(R.string.wifi_transfer_receive_all, sender.files.size))
                    }
                },
            )
            sender.files.forEach { file ->
                val activeHere = transferringId == file.id && transferProgress?.fileId == file.id
                val fileSubtitle = if (activeHere && transferProgress != null) {
                    val done = WifiDropServer.formatTransferBytes(transferProgress.bytesTransferred)
                    val tot = WifiDropServer.formatTransferBytes(maxOf(transferProgress.totalBytes, file.sizeBytes))
                    "$done / $tot · ${transferProgress.percent}%"
                } else {
                    WifiDropServer.formatTransferBytes(file.sizeBytes)
                }
                SettingsRow(
                    icon = SfIcons.MusicNote,
                    title = file.name,
                    subtitle = fileSubtitle,
                    onClick = if (transferringId == null) {
                        {
                            WifiDropServer.pullFile(context, sender, file) { ok, msg ->
                                val text = if (ok) "Saved $msg to Music/VetroWave" else msg
                                Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else {
                        null
                    },
                    trailing = if (transferringId == file.id) {
                        { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
                    } else {
                        null
                    },
                )
            }
        }
    }

    SettingsGroup(header = stringResource(R.string.wifi_transfer_received, maxOf(receivedCount, recentDrops.size))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onShowReceivedFiles,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.wifi_transfer_show_files))
            }
        }
        if (recentDrops.isEmpty()) {
            Text(
                text = "Files received over Wi-Fi are saved in Music/${DownloadStore.FOLDER} and appear here in order.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            )
        } else {
            recentDrops.forEachIndexed { idx, entry ->
                RowDivider()
                val sizeLabel = WifiDropServer.formatTransferBytes(entry.sizeBytes.coerceAtLeast(0L))
                val dateLabel = if (entry.timestampMs > 0L) {
                    DateFormat.format("MMM d, h:mm a", Date(entry.timestampMs)).toString()
                } else {
                    "Music/${DownloadStore.FOLDER}"
                }
                SettingsRow(
                    icon = SfIcons.MusicNote,
                    title = "${idx + 1}. ${entry.fileName}",
                    subtitle = "$sizeLabel · $dateLabel · Music/${DownloadStore.FOLDER}",
                    onClick = { openReceivedAudioEntry(context, entry) },
                )
            }
        }
    }
}

@Composable
private fun SendFilesSection(
    running: Boolean,
    url: String?,
    stagedFiles: List<WifiDropServer.SharedFile>,
    onPickFiles: () -> Unit,
) {
    SettingsGroup(footer = stringResource(R.string.wifi_transfer_send_hint)) {
        SettingsRow(
            icon = SfIcons.Wifi,
            title = if (running) stringResource(R.string.wifi_transfer_running) else stringResource(R.string.wifi_transfer_off),
            subtitle = if (running && url != null) {
                stringResource(R.string.wifi_transfer_running_subtitle, url)
            } else {
                stringResource(R.string.wifi_transfer_send_hint)
            },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onPickFiles,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.wifi_transfer_pick_files))
            }
            if (running) {
                OutlinedButton(onClick = { WifiDropServer.stop() }) {
                    Text(stringResource(R.string.wifi_transfer_stop))
                }
            }
        }
        if (running && url != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                QrCode(content = url, size = 168.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = url,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    if (stagedFiles.isNotEmpty()) {
        val totalStagedBytes = stagedFiles.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val stagedHeader = "${stringResource(R.string.wifi_transfer_staged_count, stagedFiles.size)} (${WifiDropServer.formatTransferBytes(totalStagedBytes)})"
        SettingsGroup(header = stagedHeader) {
            stagedFiles.forEachIndexed { idx, file ->
                if (idx > 0) RowDivider()
                SettingsRow(
                    icon = SfIcons.MusicNote,
                    title = file.name,
                    subtitle = WifiDropServer.formatTransferBytes(file.sizeBytes),
                    trailing = {
                        IconButton(onClick = { WifiDropServer.removeStagedFile(file.id) }) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReceivedFilesBottomSheet(
    context: Context,
    entries: List<WifiDropServer.TransferEntry>,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Received files (Music/${DownloadStore.FOLDER})",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            if (entries.isEmpty()) {
                Text(
                    text = "No audio files in Music/${DownloadStore.FOLDER} yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                entries.forEachIndexed { idx, entry ->
                    if (idx > 0) RowDivider()
                    val sizeLabel = WifiDropServer.formatTransferBytes(entry.sizeBytes.coerceAtLeast(0L))
                    SettingsRow(
                        icon = SfIcons.MusicNote,
                        title = "${idx + 1}. ${entry.fileName}",
                        subtitle = "$sizeLabel · Music/${DownloadStore.FOLDER}",
                        onClick = { openReceivedAudioEntry(context, entry) },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun openReceivedAudioEntry(context: Context, entry: WifiDropServer.TransferEntry) {
    val uri = entry.uriString?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "audio/*")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    if (runCatching { context.startActivity(intent) }.isFailure) {
        Toast.makeText(context, "Saved in Music/${DownloadStore.FOLDER}/${entry.fileName}", Toast.LENGTH_LONG).show()
    }
}

private fun openReceivedFilesFolder(context: Context): Boolean {
    runCatching { DownloadStore.publicMusicVetroWaveDir().mkdirs() }
    val targetDocUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMusic%2FVetroWave")
    val musicDocUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMusic")
    val candidates = buildList {
        for (pkg in listOf("com.google.android.documentsui", "com.android.documentsui")) {
            add(
                Intent(Intent.ACTION_VIEW).apply {
                    setPackage(pkg)
                    setDataAndType(targetDocUri, "vnd.android.document/directory")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        putExtra(DocumentsContract.EXTRA_INITIAL_URI, targetDocUri)
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
        }
        add(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(targetDocUri, "vnd.android.document/directory")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, targetDocUri)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
        add(
            Intent(Intent.ACTION_VIEW).apply {
                setPackage("com.google.android.documentsui")
                setDataAndType(musicDocUri, "vnd.android.document/directory")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
    }
    for (intent in candidates) {
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    Toast.makeText(context, context.getString(R.string.wifi_transfer_show_files_hint), Toast.LENGTH_LONG).show()
    return false
}
