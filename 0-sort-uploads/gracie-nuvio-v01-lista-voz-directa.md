# Lista — gracie-nuvio (v01)

## Proyecto
Fork de Nuvio (Kotlin Multiplatform, Android). AutoSync de subtitulos en `composeApp/src/commonMain/.../features/subtitlesync/` y `composeApp/src/androidMain/.../features/subtitlesync/`. Sincronizado por voz/audio en `composeApp/src/androidMain/.../features/player/audiosync/` (`AudioSyncFallback.kt`, `AudioSubtitleSyncController.kt`, `asr/`). Se compila con el release de GitHub (aqui no se compila). Reglas: `claude.md`. Nombre de APP en ZIP: `nuvio`.

## Hecho
- v01 `gracie-nuvio-v01-feat-voz-directa.zip`: en `AutoSyncPlayerCoordinator.android.kt`, con el sincronizado por audio activo, `start()` va directo a `audioFallback.takeOver(url)` sin `findTimelineRetime` (comparacion con subtitulos). Tampoco hace el `prefetch` del indice embebido en `init`. Con el audio apagado en Ajustes, todo igual que antes.
  Verificado: relectura de la edicion, llaves/parentesis balanceados, imports y `Res.string.autosync_toast_checking_audio` existen (en y es), `canTakeOver` usado igual que en el flujo anterior.

## Pendiente (en orden)
1. Parte 2: chequeo de fondo en capitulos descargados (`file:`). Hallazgos ya vistos:
   - `AudioSubtitleSyncController.setSpotSource` rechaza todo lo que no sea http/https ("not available for this stream"), asi que el muestreo de audio a lo largo del capitulo no corre en descargas.
   - `PlayerEngine.android.kt` (~linea 734) llama `rememberAutoSyncCoordinator(...)` SIN `dataSourceFactory` ni `sourceAudioUrl`, asi que `AudioSyncFallback.init` nunca llama `setSpotSource` (tampoco en streams).
   - Videos locales usan un buffer pequeno (`NuvioExoPlayerPerformanceHelper.localFileLoadControl`), asi que la captura por adelantado cubre poco.
   Plan: aceptar `file`/`content` en `setSpotSource` y pasar `dataSourceFactory` solo cuando la fuente es local; no tocar streams.

## Hallazgos (no tocados)
- Ruta libass (subtitulos ASS) `startLibass` y el coordinador libmpv siguen comparando subtitulos; el audio no los retoca (solo retoca el sidecar).
- En voz directa, si el audio nunca "habla" la burbuja "Comprobando con el audio" no tiene temporizador de cierre (igual que el fallback anterior).
- `PlayerRuntimeAutoSync.kt` ya manda candidatos vacios ("Paso 2"); la voz depende del subtitulo propio (si es ingles) o de referencias de OpenSubtitles por `videoId` (en descargas sin red puede no haber).

## Decisiones y suposiciones
- Se decide "voz directa" con `audioFallback.canTakeOver` (ajuste de audio activo y listo). Suposicion: eso es lo que el usuario llama "reconocimiento de voz".

## Verificacion
- No compilado. Ella debe: elegir un subtitulo en un capitulo en streaming con el ajuste de audio activo; esperado: aviso "Comprobando el tiempo con el audio…" sin pasar por "Analizando" largo, y luego el aviso de sincronizado por audio. Probar tambien con el ajuste de audio apagado: debe analizar como antes.

## Para retomar
Archivo tocado: `AutoSyncPlayerCoordinator.android.kt` (rama nueva en `start()` justo despues de `audioFallback.arm()`, y condicion en `init`). Siguiente paso: Parte 2 (ver Pendiente).
