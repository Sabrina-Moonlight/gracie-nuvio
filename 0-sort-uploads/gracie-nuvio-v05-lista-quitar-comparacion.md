# Lista — AutoSync por voz (gracie-nuvio)

## Hecho
- `gracie-nuvio-v01-fix-verificar-audio.zip`: ExoPlayer con srt/vtt: "Sincronizado" solo cuando el audio confirma (error ≤ 250 ms en 5 puntos). Si ve un error mayor y estable 20 s, lo corrige. Mientras tanto "En curso".
- `gracie-nuvio-v02-fix-verificar-audio-mpv.zip`: lo mismo en mpv (srt, vtt, ass).
- `gracie-nuvio-v03-fix-verificar-audio-libass.zip`: lo mismo con .ass en ExoPlayer + libass (`retimeAss` conserva estilos).
- `gracie-nuvio-v04-fix-voz-libass.zip`: en libass, si AutoSync no encuentra nada, el audio sincroniza el .ass desde cero.
- `gracie-nuvio-v05-fix-quitar-comparacion.zip`: el audio ya no prueba otros subtítulos ni los "puentea" con referencias en inglés, en ningún modo (también el respaldo normal). Los otros subtítulos solo ayudan a elegir dónde escuchar. Texto del ajuste actualizado (en y es).

## Pendiente (en este orden, una parte por ZIP)
1. **v06 fix — Casos difíciles** (desfase que crece, cortes de escena, sub de otro idioma que el audio).
   **⚠ ANTES de hacer NADA en v06, Claude debe avisarle a ella, en la primera línea de su respuesta:** "Antes de seguir necesito el log: compila v01 a v05, pon una película con AutoSync por voz activo, déjala unos minutos y pásame el log (compartir log)". No se toca código de v06 sin ese log. Qué buscar en él: "the audio checks it", "syncing it to the audio", "audio confirms", "audio says AutoSync's timing is off", "libass did not accept". Si ella dice que no puede sacar el log, ofrecer saltar a v07.
2. **v07 chore — Pruebas** (incluida `retimeAss`) y lista. Esta no necesita log.

## Para retomar
- Proyecto `gracie-nuvio` (APP = `nuvio`). Nada se compiló ni se probó aquí. Base: `gracie-nuvio-main` + ZIPs v01 a v05 encima.
- v01: `AutoSyncMpvCoordinator.kt`, `AudioSubtitleSyncController.kt` (`verifyMode`, `confirmedModel()`), `AudioSyncFallback.kt` (`verify()`, `verifyTick()`, `VERIFY_OK_MS=250`, `VERIFY_SAME_MS=150`, `VERIFY_STABLE_MS=20000`), `AutoSyncPlayerCoordinator.android.kt`, texto `autosync_toast_checking_audio`.
- v02: `AutoSyncMpvCoordinator.kt` (`verify(url, shownBody, shownPath)`), `AudioSyncFallback.kt` (`verifyMpv()`, `Target.mpvBase`).
- v03/v04: `AudioSyncFallback.kt` (`LibassSubtitleHandle`, `verifyLibass()`, `takeOverLibass()`, `beginVerification()`, `applyOnLibass()`, `retimeAss()`), `AutoSyncPlayerCoordinator.android.kt` (`startLibass`, `libassAudioHandle()`).
- v05: `AudioSubtitleSyncController.kt`: constante `COMPARE_OTHER_SUBTITLES = false` apaga `startPool` y el puente (`bridgeReferences`) en `startRecognition`. El código viejo sigue ahí, apagado (se puede reactivar poniéndola en true). Textos `audio_sync_setting_description` (en y es).
- Suposiciones v05: se deja igual lo que el audio recuerda de otras veces (`remember`/`applyRemembered`) en el modo normal. La búsqueda de otro subtítulo que hace AutoSync por texto (cambiar a otro archivo cuando el elegido no encaja) NO se tocó: es de AutoSync, no del audio. Con subtítulo que no es inglés, el audio usa solo el tiempo de la voz (VAD), sin reconocer palabras.
- iOS (`MpvSpotAudioSyncFallback.kt`) no se tocó.
- Si falla: `adb logcat` / "compartir log": busca "the audio checks it", "syncing it to the audio", "audio confirms", "audio says AutoSync's timing is off", "libass did not accept". Ya no debe salir "testing N other ... subtitles" ni "SWITCHING subtitle".
- Workflow Sort Uploads (fuera del ZIP, lo sube ella a mano a `.github/workflows/sort_uploads.yml`): ahora todo lo que haya en `0-sort-uploads` y no tenga camino a colocarse (un .md de lista, ZIP roto, carpeta, archivo oculto, archivo cuyo nombre no existe en el proyecto) se elimina y el workflow sigue. Solo frena un archivo suelto cuyo nombre está en más de un sitio (hay que ponerlo en `ROUTES.txt`). Dentro de un ZIP, un archivo suelto sin destino se omite sin error. Probado en un repo de prueba. Hay un prompt aparte (`prompt-sort-uploads-limpieza.md`) para aplicarlo a otros proyectos.
