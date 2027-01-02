package com.gracie.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gracie.app.core.ui.DialogButton
import com.gracie.app.core.ui.DialogButtons
import com.gracie.app.core.ui.DialogButtonStyle
import com.gracie.app.core.ui.DialogSurface
import com.gracie.app.core.ui.NuvioTokens
import com.gracie.app.core.ui.nuvio
import com.gracie.app.features.calendar.CalendarRepository
import com.gracie.app.features.profiles.ProfileRepository
import com.gracie.app.features.watchprogress.ContinueWatchingEnrichmentCache
import com.gracie.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_cancel
import nuvio.composeapp.generated.resources.settings_advanced_backup_export
import nuvio.composeapp.generated.resources.settings_advanced_backup_export_description
import nuvio.composeapp.generated.resources.settings_advanced_backup_export_failed
import nuvio.composeapp.generated.resources.settings_advanced_backup_export_saved
import nuvio.composeapp.generated.resources.settings_advanced_backup_import
import nuvio.composeapp.generated.resources.settings_advanced_backup_import_confirm
import nuvio.composeapp.generated.resources.settings_advanced_backup_import_description
import nuvio.composeapp.generated.resources.settings_advanced_backup_import_dialog_title
import nuvio.composeapp.generated.resources.settings_advanced_backup_import_failed
import nuvio.composeapp.generated.resources.settings_advanced_backup_import_success
import nuvio.composeapp.generated.resources.settings_advanced_backup_section
import nuvio.composeapp.generated.resources.settings_advanced_backup_warning
import nuvio.composeapp.generated.resources.settings_advanced_clear_cw_cache
import nuvio.composeapp.generated.resources.settings_advanced_clear_cw_cache_done
import nuvio.composeapp.generated.resources.settings_advanced_clear_cw_cache_subtitle
import nuvio.composeapp.generated.resources.settings_advanced_remember_last_profile
import nuvio.composeapp.generated.resources.settings_advanced_remember_last_profile_description
import nuvio.composeapp.generated.resources.settings_advanced_section_cache
import nuvio.composeapp.generated.resources.settings_advanced_section_diagnostics
import nuvio.composeapp.generated.resources.settings_advanced_section_startup
import nuvio.composeapp.generated.resources.settings_advanced_sentry_reports
import nuvio.composeapp.generated.resources.settings_advanced_sentry_reports_subtitle
import nuvio.composeapp.generated.resources.sentry_disable_dialog_subtitle
import nuvio.composeapp.generated.resources.sentry_disable_dialog_title
import nuvio.composeapp.generated.resources.sentry_enable_dialog_subtitle
import nuvio.composeapp.generated.resources.sentry_enable_dialog_title
import nuvio.composeapp.generated.resources.sentry_help_body
import nuvio.composeapp.generated.resources.sentry_help_title
import nuvio.composeapp.generated.resources.sentry_keep_enabled
import nuvio.composeapp.generated.resources.sentry_not_sent_body
import nuvio.composeapp.generated.resources.sentry_not_sent_title
import nuvio.composeapp.generated.resources.sentry_sent_body
import nuvio.composeapp.generated.resources.sentry_sent_title
import nuvio.composeapp.generated.resources.sentry_turn_off
import nuvio.composeapp.generated.resources.sentry_turn_on
import org.jetbrains.compose.resources.stringResource

internal fun LazyListScope.advancedSettingsContent(
    isTablet: Boolean,
    rememberLastProfileEnabled: Boolean,
) {
    item {
        SettingsSection(
            title = stringResource(Res.string.settings_advanced_section_startup),
            isTablet = isTablet,
        ) {
            SettingsGroup(isTablet = isTablet) {
                SettingsSwitchRow(
                    title = stringResource(Res.string.settings_advanced_remember_last_profile),
                    description = stringResource(Res.string.settings_advanced_remember_last_profile_description),
                    checked = rememberLastProfileEnabled,
                    isTablet = isTablet,
                    onCheckedChange = ProfileRepository::setRememberLastProfileEnabled,
                )
            }
        }
    }
    if (SentrySettingsRepository.isSupported) {
        item {
            val sentryEnabledFlow = remember {
                SentrySettingsRepository.ensureLoaded()
                SentrySettingsRepository.enabled
            }
            val sentryEnabled by sentryEnabledFlow.collectAsStateWithLifecycle()
            var showSentryDialog by rememberSaveable { mutableStateOf(false) }

            SettingsSection(
                title = stringResource(Res.string.settings_advanced_section_diagnostics),
                isTablet = isTablet,
            ) {
                SettingsGroup(isTablet = isTablet) {
                    SettingsSwitchRow(
                        title = stringResource(Res.string.settings_advanced_sentry_reports),
                        description = stringResource(Res.string.settings_advanced_sentry_reports_subtitle),
                        checked = sentryEnabled,
                        isTablet = isTablet,
                        onCheckedChange = { showSentryDialog = true },
                    )
                }
            }

            if (showSentryDialog) {
                SentrySettingsDialog(
                    enabled = sentryEnabled,
                    onConfirm = {
                        SentrySettingsRepository.setEnabled(!sentryEnabled)
                    },
                    onDismiss = {
                        showSentryDialog = false
                    },
                )
            }
        }
    }
    item {
        BackupSettingsSection(isTablet = isTablet)
    }
    item {
        SettingsSection(
            title = stringResource(Res.string.settings_advanced_section_cache),
            isTablet = isTablet,
        ) {
            SettingsGroup(isTablet = isTablet) {
                val scope = rememberCoroutineScope()
                var cleared by rememberSaveable { mutableStateOf(false) }
                SettingsNavigationRow(
                    title = stringResource(Res.string.settings_advanced_clear_cw_cache),
                    description = if (cleared) {
                        stringResource(Res.string.settings_advanced_clear_cw_cache_done)
                    } else {
                        stringResource(Res.string.settings_advanced_clear_cw_cache_subtitle)
                    },
                    isTablet = isTablet,
                    onClick = {
                        if (!cleared) {
                            ContinueWatchingEnrichmentCache.clearAll(ProfileRepository.activeProfileId)
                            cleared = true
                            scope.launch {
                                CalendarRepository.expireAll()
                            }
                            scope.launch {
                                WatchProgressRepository.clearLocalAndForceSnapshotRefreshFromServer(
                                    ProfileRepository.activeProfileId,
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun BackupSettingsSection(isTablet: Boolean) {
    val scope = rememberCoroutineScope()
    var exportStatus by rememberSaveable { mutableStateOf<BackupExportStatus?>(null) }
    var importStatus by rememberSaveable { mutableStateOf<BackupImportStatus?>(null) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }

    val fileActions = rememberSettingsBackupFileActions(
        onExportResult = { success ->
            exportStatus = if (success) BackupExportStatus.Saved else BackupExportStatus.Failed
        },
        onImportResult = { json ->
            if (json.isNullOrBlank()) {
                importStatus = BackupImportStatus.Failed
            } else {
                pendingImportJson = json
            }
        },
    )

    SettingsSection(
        title = stringResource(Res.string.settings_advanced_backup_section),
        isTablet = isTablet,
    ) {
        SettingsGroup(isTablet = isTablet) {
            SettingsNavigationRow(
                title = stringResource(Res.string.settings_advanced_backup_export),
                description = when (exportStatus) {
                    BackupExportStatus.Saved -> stringResource(Res.string.settings_advanced_backup_export_saved)
                    BackupExportStatus.Failed -> stringResource(Res.string.settings_advanced_backup_export_failed)
                    null -> stringResource(Res.string.settings_advanced_backup_export_description)
                },
                icon = Icons.Rounded.Upload,
                isTablet = isTablet,
                onClick = {
                    exportStatus = null
                    scope.launch {
                        val result = withContext(Dispatchers.Default) {
                            runCatching { SettingsBackup.exportActiveProfileToJson() }
                        }
                        result.onSuccess { json ->
                            val name = "nuvio-settings-profile-${ProfileRepository.activeProfileId}.json"
                            fileActions.exportJson(json, name)
                        }.onFailure {
                            exportStatus = BackupExportStatus.Failed
                        }
                    }
                },
            )
            SettingsGroupDivider(isTablet = isTablet)
            SettingsNavigationRow(
                title = stringResource(Res.string.settings_advanced_backup_import),
                description = when (importStatus) {
                    BackupImportStatus.Success -> stringResource(Res.string.settings_advanced_backup_import_success)
                    BackupImportStatus.Failed -> stringResource(Res.string.settings_advanced_backup_import_failed)
                    null -> stringResource(Res.string.settings_advanced_backup_import_description)
                },
                icon = Icons.Rounded.Download,
                isTablet = isTablet,
                onClick = {
                    importStatus = null
                    fileActions.importJson()
                },
            )
        }
        Text(
            text = stringResource(Res.string.settings_advanced_backup_warning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.nuvio.colors.textMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, start = if (isTablet) 20.dp else 16.dp, end = if (isTablet) 20.dp else 16.dp),
        )
    }

    BackupRestartDialog(isVisible = importStatus == BackupImportStatus.Success)

    val importJson = pendingImportJson
    if (importJson != null) {
        BackupImportConfirmDialog(
            onDismiss = { pendingImportJson = null },
            onConfirm = {
                scope.launch {
                    val result = withContext(Dispatchers.Default) {
                        SettingsBackup.importFromJson(importJson)
                    }
                    importStatus = when (result) {
                        is SettingsBackupResult.Success -> BackupImportStatus.Success
                        is SettingsBackupResult.Error -> BackupImportStatus.Failed
                    }
                    pendingImportJson = null
                }
            },
        )
    }
}

private enum class BackupExportStatus { Saved, Failed }
private enum class BackupImportStatus { Success, Failed }

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun BackupImportConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    DialogSurface(
        title = stringResource(Res.string.settings_advanced_backup_import_dialog_title),
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = stringResource(Res.string.settings_advanced_backup_import_confirm),
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.colors.textMuted,
        )
        DialogButtons {
            DialogButton(
                text = stringResource(Res.string.action_cancel),
                onClick = onDismiss,
            )
            DialogButton(
                text = stringResource(Res.string.settings_advanced_backup_import),
                onClick = onConfirm,
                style = DialogButtonStyle.Primary,
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SentrySettingsDialog(
    enabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    DialogSurface(
        title = stringResource(
            if (enabled) {
                Res.string.sentry_disable_dialog_title
            } else {
                Res.string.sentry_enable_dialog_title
            },
        ),
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = stringResource(
                if (enabled) {
                    Res.string.sentry_disable_dialog_subtitle
                } else {
                    Res.string.sentry_enable_dialog_subtitle
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.colors.textMuted,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s12),
        ) {
            SentryInfoSection(
                title = stringResource(Res.string.sentry_help_title),
                body = stringResource(Res.string.sentry_help_body),
            )
            SentryInfoSection(
                title = stringResource(Res.string.sentry_sent_title),
                body = stringResource(Res.string.sentry_sent_body),
            )
            SentryInfoSection(
                title = stringResource(Res.string.sentry_not_sent_title),
                body = stringResource(Res.string.sentry_not_sent_body),
            )
        }
        DialogButtons {
            DialogButton(
                text = stringResource(
                    if (enabled) {
                        Res.string.sentry_keep_enabled
                    } else {
                        Res.string.action_cancel
                    },
                ),
                onClick = onDismiss,
            )
            DialogButton(
                text = stringResource(
                    if (enabled) {
                        Res.string.sentry_turn_off
                    } else {
                        Res.string.sentry_turn_on
                    },
                ),
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                style = DialogButtonStyle.Primary,
            )
        }
    }
}

@Composable
private fun SentryInfoSection(
    title: String,
    body: String,
) {
    val tokens = MaterialTheme.nuvio
    Column(
        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s4),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = tokens.colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.colors.textMuted,
        )
    }
}
