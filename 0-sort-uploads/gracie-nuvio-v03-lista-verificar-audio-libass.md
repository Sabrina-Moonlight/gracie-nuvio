# Lista — AutoSync por voz (gracie-nuvio)

## Hecho
- `gracie-nuvio-v01-fix-verificar-audio.zip`: en ExoPlayer con subtítulos de texto (srt/vtt), "Sincronizado" solo sale cuando el audio confirma el tiempo (error ≤ 250 ms en 5 puntos de la película). Si el audio ve un error mayor y estable 20 s de reproducción, lo corrige encima. Mientras no confirma, la etiqueta queda "En curso".
- `gracie-nuvio-v02-fix-verificar-audio-mpv.zip`: lo mismo en el motor mpv (srt, vtt, ass).
- `gracie-nuvio-v03-fix-verificar-audio-libass.zip`: lo mismo con .ass en ExoPlayer + libass. AutoSync aplica su texto, el audio lo comprueba y, si hace falta, reemplaza la pista de libass por el .ass con los tiempos corregidos (se conservan estilos). Si el audio deja de confirmar, vuelve al texto de AutoSync. Si AutoSync elige un srt/vtt dentro de esa ruta, usa la comprobación normal del sidecar.

## Pendiente (en este orden, una parte por ZIP)
1. **v04 feat — La voz manda:** cuando el ajuste está activo, decide el audio (no la comparación con otros subs); el texto solo ayuda.
2. **v05 fix — Quitar de la decisión la búsqueda de otros subs y el "puente"** (también en el modo respaldo normal).
3. **v06 fix — Casos difíciles:** desfase que crece, cortes de escena, sub de otro idioma que el audio. Ajustar con logs reales.
4. **v07 chore — Pruebas** (incluida `retimeAss`) y lista.

## Para retomar
- Proyecto `gracie-nuvio` (APP = `nuvio`). Nada se compiló ni se probó aquí. Base: `gracie-nuvio-main` + ZIPs v01, v02, v03 encima.
- v01: `AutoSyncMpvCoordinator.kt`, `AudioSubtitleSyncController.kt` (`verifyMode`, `confirmedModel()`), `AudioSyncFallback.kt` (`verify()`, `verifyTick()`, `VERIFY_OK_MS=250`, `VERIFY_SAME_MS=150`, `VERIFY_STABLE_MS=20000`), `AutoSyncPlayerCoordinator.android.kt`, textos `autosync_toast_checking_audio` (en y es).
- v02: `AutoSyncMpvCoordinator.kt` (`verify(url, shownBody, shownPath)`, `RetimedFile`), `AudioSyncFallback.kt` (`verifyMpv()`, `Target.mpvBase`).
- v03: `AudioSyncFallback.kt` (clase `LibassSubtitleHandle`, `verifyLibass()`, `beginVerification()` común a mpv y libass, `applyOnLibass()`, `retimeAss()`, `Target.libass`, `stop()` restaura el texto de AutoSync), `AutoSyncPlayerCoordinator.android.kt` (`startLibass` arma el audio, llama a verificar en sus dos finales y desarma si no comprueba).
- Suposiciones v03: la pista de libass se reemplaza con `AutoSyncLibassSubtitles.apply(assHandler, addonSubtitleTrackId(url), texto)`; los cues para el audio salen de leer el .ass con el mismo lector que ya usaba mpv. En libass, si AutoSync falla, el audio todavía NO toma el relevo (eso es parte de v04/v05).
- iOS (`MpvSpotAudioSyncFallback.kt`) no se tocó.
- Si falla: `adb logcat` / "compartir log": busca "the audio checks it", "audio confirms", "audio says AutoSync's timing is off", "libass did not accept".
