/**
 * vivimusic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.music.vivi.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import com.music.vivi.LocalPlayerAwareWindowInsets
import com.music.vivi.LocalPlayerConnection
import com.music.vivi.db.entities.FormatEntity
import com.music.vivi.db.entities.LyricsEntity
import com.music.vivi.models.MediaMetadata
import com.music.vivi.lyrics.voice.VoiceProbe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import com.music.vivi.R
import com.music.vivi.lyrics.voice.VoiceModel
import com.music.vivi.ui.component.IconButton
import com.music.vivi.ui.component.Material3SettingsGroup
import com.music.vivi.ui.component.Material3SettingsItem
import com.music.vivi.ui.utils.backToMain
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceModelSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    val state by VoiceModel.state.collectAsState()

    val playerConnection = LocalPlayerConnection.current
    val metaFlow = remember(playerConnection) { playerConnection?.mediaMetadata ?: MutableStateFlow<MediaMetadata?>(null) }
    val formatFlow = remember(playerConnection) { playerConnection?.currentFormat ?: flowOf<FormatEntity?>(null) }
    val lyricsFlow = remember(playerConnection) { playerConnection?.currentLyrics ?: flowOf<LyricsEntity?>(null) }
    val meta by metaFlow.collectAsState()
    val format by formatFlow.collectAsState(initial = null)
    val lyrics by lyricsFlow.collectAsState(initial = null)
    val probe by VoiceProbe.state.collectAsState()

    // Al abrir la pantalla se lee el disco (el modelo puede estar de una vez anterior).
    LaunchedEffect(Unit) { VoiceModel.refresh(context) }

    val statusText = when {
        state.downloading -> stringResource(R.string.voice_model_downloading, (state.progress * 100).roundToInt())
        state.downloaded -> stringResource(R.string.voice_model_ready, VoiceModel.DOWNLOAD_MB)
        state.error != null -> stringResource(R.string.voice_model_error, state.error ?: "")
        else -> stringResource(R.string.voice_model_missing, VoiceModel.DOWNLOAD_MB)
    }

    val testText = when {
        state.testing -> stringResource(R.string.voice_model_testing)
        state.testResult == null -> null
        state.testOk -> stringResource(R.string.voice_model_test_ok, state.testResult ?: "")
        state.testResult == "no_model" -> stringResource(R.string.voice_model_test_no_model)
        else -> stringResource(R.string.voice_model_test_fail, state.testResult ?: "")
    }

    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Material3SettingsGroup(
            title = stringResource(R.string.voice_model_title),
            items = listOfNotNull(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.voice_model_status)) },
                    description = {
                        Column {
                            Text(statusText)
                            if (state.downloading) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { state.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    },
                ),
                when {
                    state.downloading -> Material3SettingsItem(
                        icon = painterResource(R.drawable.close),
                        title = { Text(stringResource(R.string.voice_model_cancel)) },
                        onClick = { VoiceModel.cancelDownload() },
                    )
                    !state.downloaded -> Material3SettingsItem(
                        icon = painterResource(R.drawable.download),
                        title = { Text(stringResource(R.string.voice_model_download)) },
                        description = { Text(stringResource(R.string.voice_model_download_desc, VoiceModel.DOWNLOAD_MB)) },
                        onClick = { VoiceModel.download(context) },
                    )
                    else -> null
                },
                if (state.downloaded && !state.downloading) {
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.lyrics),
                        title = { Text(stringResource(R.string.voice_model_test)) },
                        description = {
                            Text(testText ?: stringResource(R.string.voice_model_test_desc))
                        },
                        enabled = !state.testing,
                        onClick = { VoiceModel.test(context) },
                    )
                } else null,
                if (state.downloaded && !state.downloading) {
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.delete),
                        title = { Text(stringResource(R.string.voice_model_delete)) },
                        description = { Text(stringResource(R.string.voice_model_delete_desc)) },
                        enabled = !state.testing,
                        onClick = { VoiceModel.delete(context) },
                    )
                } else null,
            ),
        )
        if (state.downloaded && !state.downloading) {
            Spacer(modifier = Modifier.height(16.dp))
            Material3SettingsGroup(
                title = stringResource(R.string.voice_probe_title),
                items = listOf(
                    if (probe.running) {
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.close),
                            title = { Text(stringResource(R.string.voice_probe_cancel)) },
                            description = { Text(probe.stage) },
                            onClick = { VoiceProbe.cancel() },
                        )
                    } else {
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.mic),
                            title = { Text(stringResource(R.string.voice_probe_run)) },
                            description = {
                                Text(meta?.title ?: stringResource(R.string.voice_probe_no_song))
                            },
                            enabled = meta != null,
                            onClick = {
                                val m = meta
                                if (m != null) {
                                    VoiceProbe.run(
                                        context = context,
                                        mediaId = m.id,
                                        title = m.title,
                                        contentLength = format?.takeIf { it.id == m.id }?.contentLength,
                                        lyricsText = lyrics?.takeIf { it.id == m.id }?.lyrics,
                                    )
                                }
                            },
                        )
                    },
                ),
            )
            val report = probe.report
            if (report != null && !probe.running) {
                Spacer(modifier = Modifier.height(12.dp))
                SelectionContainer {
                    Text(
                        text = report,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                }
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("voice-probe", report))
                        Toast.makeText(context, context.getString(R.string.voice_probe_copied), Toast.LENGTH_SHORT).show()
                    },
                ) { Text(stringResource(R.string.voice_probe_copy)) }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.voice_model_note),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    TopAppBar(
        title = { Text(stringResource(R.string.voice_model_title)) },
        navigationIcon = {
            IconButton(
                onClick = navController::navigateUp,
                onLongClick = navController::backToMain,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        }
    )
}
