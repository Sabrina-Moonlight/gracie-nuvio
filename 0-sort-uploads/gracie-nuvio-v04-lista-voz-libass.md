# Lista — AutoSync por voz (gracie-nuvio)

## Hecho
- `gracie-nuvio-v01-fix-verificar-audio.zip`: ExoPlayer con srt/vtt: "Sincronizado" solo cuando el audio confirma (error ≤ 250 ms en 5 puntos). Si ve un error mayor y estable 20 s, lo corrige. Mientras tanto "En curso".
- `gracie-nuvio-v02-fix-verificar-audio-mpv.zip`: lo mismo en mpv (srt, vtt, ass).
- `gracie-nuvio-v03-fix-verificar-audio-libass.zip`: lo mismo con .ass en ExoPlayer + libass (`retimeAss` conserva estilos).
- `gracie-nuvio-v04-fix-voz-libass.zip`: en libass, si AutoSync no encuentra nada con qué comparar, el audio sincroniza el .ass desde cero (como ya hacían ExoPlayer con texto y mpv). Con esto, en las tres rutas el audio decide la etiqueta y las correcciones.

## Pendiente (en este orden, una parte por ZIP)
1. **v05 fix — Quitar de la decisión la búsqueda de otros subs y el "puente"**, también en el modo respaldo normal. Esto es lo que aún deja decidir al texto (cambiar a otro subtítulo porque "encaja mejor"). Aquí también hay que cambiar el texto del ajuste (`audio_sync_setting_description`, en y es), que hoy dice "cuando AutoSync no logra emparejarlos".
2. **v06 fix — Casos difíciles:** desfase que crece, cortes de escena, sub de otro idioma que el audio. Ajustar con logs reales.
3. **v07 chore — Pruebas** (incluida `retimeAss`) y lista.

## Para retomar
- Proyecto `gracie-nuvio` (APP = `nuvio`). Nada se compiló ni se probó aquí. Base: `gracie-nuvio-main` + ZIPs v01 a v04 encima.
- v01: `AutoSyncMpvCoordinator.kt`, `AudioSubtitleSyncController.kt` (`verifyMode`, `confirmedModel()`), `AudioSyncFallback.kt` (`verify()`, `verifyTick()`, `VERIFY_OK_MS=250`, `VERIFY_SAME_MS=150`, `VERIFY_STABLE_MS=20000`), `AutoSyncPlayerCoordinator.android.kt`, texto `autosync_toast_checking_audio` (en y es).
- v02: `AutoSyncMpvCoordinator.kt` (`verify(url, shownBody, shownPath)`, `RetimedFile`), `AudioSyncFallback.kt` (`verifyMpv()`, `Target.mpvBase`).
- v03: `AudioSyncFallback.kt` (`LibassSubtitleHandle`, `verifyLibass()`, `beginVerification()`, `applyOnLibass()`, `retimeAss()`, `Target.libass`), `AutoSyncPlayerCoordinator.android.kt` (`startLibass`).
- v04: `AudioSyncFallback.kt` (`takeOverLibass()`; `stop()` también restaura el .ass si el audio lo había cambiado sin verificación), `AutoSyncPlayerCoordinator.android.kt` (`libassAudioHandle()`, rama "no encontró nada" de `startLibass`).
- Suposición v04: la pista original del .ass se vuelve a descargar para dar los cues al audio (una descarga extra solo cuando AutoSync no encuentra nada).
- iOS (`MpvSpotAudioSyncFallback.kt`) no se tocó.
- Si falla: `adb logcat` / "compartir log": busca "the audio checks it", "syncing it to the audio", "audio confirms", "audio says AutoSync's timing is off", "libass did not accept".
