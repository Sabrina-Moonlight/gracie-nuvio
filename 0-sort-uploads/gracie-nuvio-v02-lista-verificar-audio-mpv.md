# Lista — AutoSync por voz (gracie-nuvio)

## Hecho
- `gracie-nuvio-v01-fix-verificar-audio.zip`: en ExoPlayer con subtítulos de texto (srt/vtt), "Sincronizado" solo sale cuando el audio confirma el tiempo (error ≤ 250 ms en 5 puntos de la película). Si el audio ve un error mayor y estable 20 s de reproducción, lo corrige encima. Mientras no confirma, la etiqueta queda "En curso".
- `gracie-nuvio-v02-fix-verificar-audio-mpv.zip`: lo mismo en el motor mpv (cualquier formato: srt, vtt, ass). AutoSync aplica su copia del subtítulo y el audio la comprueba. Si corrige, carga una copia nueva (srt) y quita la anterior. Si el audio deja de confirmar, vuelve a la copia de AutoSync (no al original).

## Pendiente (en este orden, una parte por ZIP)
1. **v03 fix — libass (.ass en ExoPlayer):** `startLibass` en `AutoSyncPlayerCoordinator.android.kt`. Hoy ahí el audio ni se arma (no hay sidecar). Hay que: armar el audio, sacar los cues del .ass retimado, y aplicar la corrección con `AutoSyncLibassSubtitles.apply(...)`. Parte grande.
2. **v04 feat — La voz manda:** cuando el ajuste está activo, decide el audio (no la comparación con otros subs); el texto solo ayuda.
3. **v05 fix — Quitar de la decisión la búsqueda de otros subs y el "puente"** (también en el modo respaldo normal).
4. **v06 fix — Casos difíciles:** desfase que crece, cortes de escena, sub de otro idioma que el audio. Ajustar con logs reales.
5. **v07 chore — Pruebas** y lista.

## Para retomar
- Proyecto `gracie-nuvio` (APP = `nuvio`). Nada se compiló ni se probó aquí.
- Archivos tocados en v01: `AutoSyncMpvCoordinator.kt` (interfaz), `AudioSubtitleSyncController.kt` (`verifyMode`, `confirmedModel()`), `AudioSyncFallback.kt` (`verify()`, `verifyTick()`, `VERIFY_OK_MS=250`, `VERIFY_SAME_MS=150`, `VERIFY_STABLE_MS=20000`), `AutoSyncPlayerCoordinator.android.kt`, textos `autosync_toast_checking_audio` (en y es).
- Archivos tocados en v02: `AutoSyncMpvCoordinator.kt` (la interfaz ahora es `verify(url, shownBody, shownPath)`; `writeRetimedSubtitle` devuelve `RetimedFile(path, text)`; si el audio comprueba, no se desarma el audio y sale "Comprobando…"), `AudioSyncFallback.kt` (`verifyMpv()`, y `Target.mpvBase`: lo que mpv muestra sin la copia del audio; en verificación es la copia de AutoSync).
- Suposiciones v02: el respaldo de iOS (`MpvSpotAudioSyncFallback.kt`) no se tocó: usa el `verify` por defecto (false), así que ahí AutoSync marca como antes. Si el muestreo de audio está en OFF en mpv, no hay comprobación y AutoSync marca como antes.
- El proyecto base es `gracie-nuvio-main` + el ZIP v01 encima.
- Si falla: `adb logcat` / "compartir log": busca "the audio checks it", "audio confirms" y "audio says AutoSync's timing is off".
