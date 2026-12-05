# Lista — AutoSync por voz (gracie-nuvio)

## Hecho
- `gracie-nuvio-v01-fix-verificar-audio.zip`: en ExoPlayer con subtítulos de texto (srt/vtt), "Sincronizado" ya no sale tras comparar con otros subs. Sale solo cuando el audio confirma el tiempo (error ≤ 250 ms en 5 puntos de la película). Si el audio ve un error mayor y estable 20 s de reproducción, lo corrige encima. Mientras no confirma, la etiqueta queda "En curso". Esta comprobación no usa otros subs, ni cambia de subtítulo, ni usa sincronías recordadas.

## Pendiente (en este orden, una parte por ZIP)
1. **v02 fix — Mismo cambio en las otras dos rutas:** subtítulos .ass con libass (`startLibass` en `AutoSyncPlayerCoordinator.android.kt`) y motor mpv (`AutoSyncMpvCoordinator.kt` + `AudioSyncFallback` modo mpv).
2. **v03 feat — La voz manda:** cuando el ajuste está activo, decide el audio (no la comparación con otros subs); el texto solo ayuda.
3. **v04 fix — Quitar de la decisión la búsqueda de otros subs y el "puente"** (también en el modo respaldo normal).
4. **v05 fix — Casos difíciles:** desfase que crece, cortes de escena, sub de otro idioma que el audio. Ajustar con logs reales.
5. **v06 chore — Pruebas** y lista.

## Para retomar
- Proyecto `gracie-nuvio` (APP = `nuvio`). Nada se compiló ni se probó aquí.
- Archivos tocados en v01: `AutoSyncMpvCoordinator.kt` (interfaz: `verify` por defecto false), `AudioSubtitleSyncController.kt` (`verifyMode`, `confirmedModel()`, sin pool/remember/puente en ese modo), `AudioSyncFallback.kt` (`verify()`, `verifyTick()`, constantes `VERIFY_OK_MS=250`, `VERIFY_SAME_MS=150`, `VERIFY_STABLE_MS=20000`), `AutoSyncPlayerCoordinator.android.kt` (llama a `verify` en vez de marcar), textos `autosync_toast_checking_audio` (en y es).
- Si el audio no puede comprobar (sin modelo, sin voz, pocas líneas), el resultado de AutoSync se queda aplicado y la etiqueta sigue "En curso" (con `Failed` del audio sale "Falló").
- Con sub no inglés, la comprobación usa solo el tiempo de la voz (VAD); con sub inglés también las palabras reconocidas.
- Si falla: `adb logcat` / "compartir log": busca "audio confirms" y "audio says AutoSync's timing is off".
