# Lista — gracie-nuvio (v04)

## Proyecto
Fork de Nuvio (Kotlin Multiplatform, Android). AutoSync de subtitulos en `composeApp/src/commonMain/.../features/subtitlesync/` y `composeApp/src/androidMain/.../features/subtitlesync/`. Sincronizado por voz/audio en `composeApp/src/androidMain/.../features/player/audiosync/` (`AudioSyncFallback.kt`, `AudioSubtitleSyncController.kt`, `asr/`). Se compila con el release de GitHub (aqui no se compila). Reglas: `claude.md`. APP en ZIP: `nuvio`.
Como funciona la voz (comprobado en codigo): `AudioSubtitleSyncController.startRecognition` compara las palabras oidas con un subtitulo en INGLES: el propio si es ingles (`looksEnglish`), o referencias en ingles de OpenSubtitles (`setContent` -> `loadFallbackCandidates`, url `opensubtitles-v3.strem.io`) unidas al subtitulo por patron de tiempos (`SubtitleBridge`). Sin referencia en ingles cae a "speech detection" (mas lenta). `PlayerRuntimeAutoSync.kt` manda candidatos de addons vacios (Paso 2), asi que las referencias salen solo de OpenSubtitles por `type/videoId`.

## Hecho
- v01 `gracie-nuvio-v01-feat-voz-directa.zip`: `AutoSyncPlayerCoordinator.android.kt`, con audio activo `start()` va directo a `audioFallback.takeOver(url)` sin `findTimelineRetime`; sin prefetch del indice embebido. Audio apagado = igual que antes. NO toca la busqueda de referencias en ingles (esa vive en el controlador y sigue igual).
- v02 `gracie-nuvio-v02-feat-muestreo-descargas.zip`: muestreo de audio a lo largo del capitulo en descargas (`file:`).
  - `AudioSubtitleSyncController.kt`: `setSpotSource` acepta `file`/`content` (marca `local`); `SpotSource.local`; el muestreo local no se frena por datos moviles y usa el tope `MAX_SPOT_BYTES`.
  - `PlayerEngine.android.kt` (`ExoPlayerSurface`, llamada a `rememberAutoSyncCoordinator`): pasa `dataSourceFactory = dataSourceFactory.takeIf { isLocalFileSource }`. Streams siguen sin cambios (`null`).
  Verificado: diff contra el original, `source.local` solo en los 2 sitios donde `source` existe, `dataSourceFactory` e `isLocalFileSource` estan en el mismo composable (lineas ~347 y ~365 antes de ~747), import `DataSource` ya existe, sintaxis releida.

- v03 `gracie-nuvio-v03-feat-referencias-locales.zip`: en capitulos descargados, los subtitulos guardados con la descarga (`file:`) en ingles sirven de referencia a la voz SIN internet.
  - `AutoSyncPlayerEngineController.android.kt` (`rememberAutoSyncCoordinator`): `LaunchedEffect` manda los `externalSubtitles` que son `file:` a `coordinator.setLocalReferences`.
  - `AutoSyncPlayerCoordinator.android.kt` (base v01 + 1 linea) y `AudioSyncFallback.kt`: `setLocalReferences` pasa la lista al controlador.
  - `AudioSubtitleSyncController.kt`: `localReferences` entra en `englishCandidates()` (antes que OpenSubtitles); nunca se ofrecen como alternativas para cambiar de subtitulo (`startPool` solo usa `candidates`); el subtitulo elegido no se usa como referencia de si mismo; si su idioma en el manifiesto es ingles cuenta como ingles. La lectura de `file:` ya la soportaba `httpGetTextWithHeaders`.
  Verificado: grep de usos, llaves/parentesis balanceados, tipos (`StreamSubtitle.url/language/name`), v01 y v02 siguen dentro de los archivos del ZIP.

- v04 `gracie-nuvio-v04-fix-burbuja-voz.zip`: `AudioSyncFallback.kt`, `startUnconfirmedTimer(url, afterAutoSync)` ahora corre tambien en voz directa. Si en 120 s el audio no dio ningun estado, la burbuja "Comprobando con el audio" pasa a "No se pudo sincronizar • no se cambio el tiempo" (`autosync_toast_failed`, ya existia). Si el audio logra algo despues, su aviso lo reemplaza. Con `afterAutoSync=true` sigue igual (aviso "audio no pudo confirmarlo"). Verificado: llaves, import nuevo, usos de la funcion (1 llamada, 1 definicion).

## Pendiente (en orden)
1. Nada de lo pedido. Esperar resultado de su prueba.

## Hallazgos (no tocados)
- En streams (http) el muestreo a lo largo de la pelicula NO corre: `PlayerEngine` nunca paso `dataSourceFactory` (asi estaba en el original). No lo active para no cambiar streaming (gasta datos y ancho de banda).
- El muestreo solo corre en videos de 20 min o mas (`MIN_SAMPLED_FILM_MS`) y tras oir ~5 s de audio.
- Descargas sin red: resuelto en v03 SI la descarga guardo algun subtitulo en ingles (manifiesto de `DownloadSubtitles`); si no guardo ninguno, sigue la deteccion de habla.
- Ruta libass (`startLibass`) y coordinador libmpv siguen comparando subtitulos.
- Un `content:` de proveedor de descargas (authority con "downloads") no cuenta como local en `isLocalFileSource`; las descargas de la app son `file:`, asi que no afecta.

## Decisiones y suposiciones
- "Voz directa" = `audioFallback.canTakeOver` (ajuste de audio activo y listo).
- Se pasa `dataSourceFactory` solo si `isLocalFileSource`; `sourceAudioUrl` no se pasa (en local el audio es el mismo archivo).

## Verificacion
- No compilado (no hay compilador Kotlin aqui). Comprobado por diff, grep de usos y relectura.
- Ella debe probar: (1) streaming con audio activo: aviso "Comprobando el tiempo con el audio…" y luego sincronizado (la voz usa los subtitulos en ingles de OpenSubtitles en segundo plano; puede tardar unos segundos si el subtitulo no es ingles). (2) Capitulo descargado de 20+ min, con red y wifi: elegir subtitulo; debe sincronizar con voz y sin quedarse en datos moviles. Audio apagado: analiza como antes.
- Si falla la compilacion: copiar la linea roja del error.

## Para retomar
Archivos tocados: v04 `AudioSyncFallback.kt` (temporizador); v03 controlador, `AudioSyncFallback.kt`, coordinador, `AutoSyncPlayerEngineController.android.kt`; v01 `AutoSyncPlayerCoordinator.android.kt`; v02 `AudioSubtitleSyncController.kt` (`setSpotSource`, `maybeSampleSpots`, `sampleSpots`, clase `SpotSource`) y `PlayerEngine.android.kt` (~linea 747). Siguiente paso: esperar resultado de su prueba. IMPORTANTE: el ZIP v03 trae el coordinador con los cambios de v01 mas 1 linea; v02 trae PlayerEngine.android.kt (no repetido en v03).
