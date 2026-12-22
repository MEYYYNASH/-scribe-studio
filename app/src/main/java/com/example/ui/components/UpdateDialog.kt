package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.formatFileSize
import com.example.data.updater.AppReleaseInfo
import com.example.data.updater.DownloadStatus
import com.example.data.updater.UpdateDownloadState
import com.example.ui.theme.EmeraldSuccess

@Composable
fun AppUpdateDialog(
    release: AppReleaseInfo,
    downloadState: UpdateDownloadState,
    onUpdateNow: () -> Unit,
    onPause: () -> Unit,
    onInstall: () -> Unit,
    onSkipVersion: () -> Unit,
    onUpdateLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onUpdateLater,
        icon = {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = "App update available",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Update Available • v${release.version}",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = release.apkName ?: "ScribeStudio-v${release.version}.apk",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (release.apkSizeBytes > 0L) {
                        Text(
                            text = formatFileSize(release.apkSizeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = release.releaseNotes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
                )

                if (!release.expectedSha256.isNullOrBlank()) {
                    Text(
                        text = "SHA-256: ${release.expectedSha256.take(20)}...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when (downloadState.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        val pct = (downloadState.progress * 100).toInt()
                        Text(
                            text = if (downloadState.status == DownloadStatus.PAUSED) {
                                "Paused at $pct% (${formatFileSize(downloadState.bytesDownloaded)})"
                            } else {
                                "Downloading $pct% (${formatFileSize(downloadState.bytesDownloaded)} / ${formatFileSize(downloadState.totalBytes)})"
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    DownloadStatus.VERIFYING -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Verifying APK SHA-256 checksum...",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    DownloadStatus.READY_TO_INSTALL -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "APK verified",
                                tint = EmeraldSuccess
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "APK verified. Tap Install to launch Android Installer.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = EmeraldSuccess
                            )
                        }
                    }
                    DownloadStatus.FAILED -> {
                        Text(
                            text = downloadState.errorMessage ?: "Download failed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    DownloadStatus.IDLE -> Unit
                }
            }
        },
        confirmButton = {
            when (downloadState.status) {
                DownloadStatus.IDLE -> {
                    Button(
                        onClick = onUpdateNow,
                        modifier = Modifier.testTag("update_now_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Update Now")
                    }
                }
                DownloadStatus.DOWNLOADING -> {
                    OutlinedButton(
                        onClick = onPause,
                        modifier = Modifier.testTag("pause_download_button")
                    ) {
                        Icon(Icons.Filled.Pause, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pause")
                    }
                }
                DownloadStatus.PAUSED -> {
                    Button(
                        onClick = onUpdateNow,
                        modifier = Modifier.testTag("resume_download_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Resume")
                    }
                }
                DownloadStatus.FAILED -> {
                    Button(
                        onClick = onUpdateNow,
                        modifier = Modifier.testTag("retry_download_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
                DownloadStatus.READY_TO_INSTALL -> {
                    Button(
                        onClick = onInstall,
                        modifier = Modifier.testTag("install_apk_button")
                    ) {
                        Text("Install Update")
                    }
                }
                DownloadStatus.VERIFYING -> Unit
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onSkipVersion,
                    modifier = Modifier.testTag("skip_version_button")
                ) {
                    Text("Skip Version")
                }
                TextButton(
                    onClick = onUpdateLater,
                    modifier = Modifier.testTag("update_later_button")
                ) {
                    Text("Later")
                }
            }
        }
    )
}
