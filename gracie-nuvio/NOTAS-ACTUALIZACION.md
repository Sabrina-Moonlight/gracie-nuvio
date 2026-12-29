# NOTAS-ACTUALIZACION.md — Para la IA que haga la próxima actualización de Nuvio

Léelo junto con `claude.md`. Aquí está lo aprendido en la actualización 0.6.10 → 0.6.11-beta. Si algo de aquí ya no sirve, cámbialo y entrega este archivo en el ZIP.

## Método (el único que se usa)
- Workflow **Update Nuvio** (`.github/workflows/update-nuvio.yml`): compara 3 versiones (Nuvio viejo, Gracie actual, Nuvio nuevo) y mezcla archivo por archivo en una rama aparte `actualizacion-<version>`. `main` no cambia hasta que ella fusione.
- Ella lo lanza en Actions → Update Nuvio. Solo escribe la versión nueva (etiqueta de Nuvio, ej. `0.6.12-beta`); la vieja se lee de `BASE-NUVIO.txt` (en la **raíz** del repo).
- `apply_gracie.sh`, Apply Gracie y Fetch Original ya no existen / no se usan. No reconstruyas `apply_gracie.sh`. Fetch Original pisaba los archivos de Gracie.
- Al fusionar una actualización, `BASE-NUVIO.txt` debe quedar con la versión nueva (entrégalo en un ZIP con `ROUTES.txt`).

## Qué es de Gracie (el workflow lo respeta)
- Archivos solo suyos (burbuja AutoSync, ajuste de audio, barra pill, caché, volumen, iconos…): no se tocan.
- Archivos de Nuvio que ella modificó y Nuvio no: se quedan.
- Lo que ella **quitó a propósito** y no debe volver: iPhone (`iosApp/`, `composeApp/src/ios*`), `desktopMain`, `nativeInterop`, `scripts/`, `Docs/`, `assets/`, y los idiomas `values-xx` que no tiene (conserva `values` y `values-es`).

## Cambios de comportamiento de Gracie que NO deben perderse
Después de cada actualización comprueba que siguen y que Nuvio no los devolvió:
- **Seek Preview quitado**: no debe existir `showHorizontalSeekPreview` (aviso con la hora al arrastrar horizontalmente). Archivos: `PlayerSurfaceGestures.kt`, `PlayerScreenRuntimeGestureActions.kt`, `PlayerScreenRuntimeUi.kt` y los tests `PlayerSurfaceGesturesTest`, `PlayerGestureOverlayTest`, `NextEpisodeCardTest`. El gesto de buscar (se aplica al soltar) sí debe seguir. Si reaparece, quítalo con el cambio mínimo y revisa que compile.
- **El progreso no se marca como visto al salirte cerca del final**: `isProgressComplete` (`WatchingPolicies.kt`) solo devuelve true si el video terminó (`isEnded`); `WatchProgressCompletionPercentThreshold` (`WatchProgressModels.kt`) vale `100f`, no `90f`. Tests ajustados: `WatchProgressRulesTest`, `InfusePlaybackTest`. Si Nuvio cambia esas reglas, vuelve a aplicarlo.
- **Excepción (pedida por ella):** al pasar al SIGUIENTE capítulo estando en los créditos, el anterior sí queda visto (`flushBeforeEpisodeSwitch`, `PlayerNextEpisodeAutoPlay.kt`). Salir o cerrar cerca del final sigue sin marcarlo.
- Pausa y salida se reintentan en Trakt, Simkl y MDBList.
- **Cola sin internet** (`PendingScrobbleQueue.kt`): el coordinador anota pausa/salida antes de enviar. Si upstream cambia `TrackingScrobbleCoordinator` o los datos del evento, conservarlo. Los scrobblers deben lanzar error (no callar) si no hay conexión.
- **Guardado del progreso en segundo plano**: `onSnapshot` (`PlayerScreenRuntimeUi.kt`) llama a `handlePlaybackSignalsInBackground()` cuando la app no está en pantalla (Compose no recompone ahí). La pausa de Trakt se anota en la app (`TraktScrobbleRepository.kt`) y mover la posición en pausa se reenvía (`sendMovedPausePosition`).

## Qué pasó en 0.6.10 → 0.6.11-beta
- Análisis: 92 archivos solo de Gracie, 77 de Nuvio modificados por ella, 15 solo cambiados por Nuvio, 12 por ambos, 389 quitados por Gracie a propósito.
- Choques de texto (3 archivos, 4 choques), todos de AutoSync: `AutoSyncPlaybackSettings.kt`, `AutoSyncMpvCoordinator.kt`, `AutoSyncPlayerCoordinator.android.kt`.

## Qué pasó en 0.6.11-beta → 1.1.0-beta.2
- Resumen del workflow: 16 choques de texto, resueltos en 4 entregas (idiomas/versión/biblioteca, debrid/streams, reproductor, PlayerEngine). Casi todos eran el mismo cambio que Nuvio y Gracie hicieron por separado (`forceRefresh`, `sourceFromLinkCache`): se queda la versión de Nuvio, que ya incluye lo de Gracie.
- **Fallo del workflow:** trajo `values-uk` y `values-zh` como «nuevos» aunque Gracie solo tiene `values` y `values-es`. Hay que borrarlos (DELETE.txt) y no dejar `uk`/`zh` en `locale_config.xml` ni en `AppLanguage.kt`.
- Textos nuevos de Nuvio: hay que traducirlos a `values-es` (si no, salen en inglés).
- `Version.xcconfig` (iosApp/Configuration) es de donde Android lee la versión: choca siempre; poner la de Nuvio nueva.
- Gracie quitó a propósito `settings_playback_threshold_minutes` y `player_engine_unavailable_rebuild`; no se usan, no devolverlos.
- Revisión sin compilar hecha: sin marcas de choque, imports y `Res.string`/`Res.drawable` definidos, `expect` con `actual`, miembros llamados en los objetos que cambió Nuvio, Seek Preview sigue quitado, progreso 100 %.

## Lo aprendido (revísalo en la próxima actualización)
- Los choques de texto no son todo. Busca también archivos SOLO de Gracie que llamen funciones cuya firma cambió Nuvio (caso: Nuvio quitó el argumento `preferredSubtitleLanguage` de `AutoSyncPlaybackSettingsRows`, y `NuvioReshapedSettingsPage.kt` lo seguía pasando), recursos `Res.string` nuevos y métodos nuevos en interfaces (Nuvio añadió `setSubtitleUriWithRestoredAutoSync`; está implementado en `AutoSyncPlayerEngineController.android.kt` y `AutoSyncMpvCoordinator.kt`).
- Gracie renombró `operationToken` a `libassOperationToken` y `retryOperationToken`. Todo código nuevo de Nuvio que use `operationToken` hay que adaptarlo en los archivos de AutoSync.
- Archivos de Nuvio que Gracie usa y cambiaron sin choque (revisa firmas y llamadas): `AuthStorage` (+ `.android`) y `AuthRepository` ← `MainActivity.kt` y `HomeScreen.kt`; `HomeHeroSection` ← `HomeScreen.kt`; `AutoSyncPreferencesRepository` y `AutoSyncMpvCoordinator` ← archivos de AutoSync. Nuvio añadió archivos nuevos que otros necesitan (`AuthSessionErrors.kt`, `BackdropFocus*.kt`, `MdbListRemapCache.kt`).
- Revisión antes de entregar un arreglo: sin marcas de choque, llaves y paréntesis balanceados, todos los `Res.string` usados definidos. Aquí no se compila: la prueba real es el release.

## Limpieza (lo que Gracie quitó a propósito)
- Antes de resolver choques, lee `gracie-nuvio/ELIMINADO-GRACIE.md`: lista todo lo quitado en la limpieza (archivos, funciones, strings) y lo que NO se debe tocar.
- Regla: si algo de esa lista reaparece, NO es novedad de Nuvio: es viejo y el workflow lo trajo de vuelta. Se quita otra vez. Solo se devuelve la pieza mínima si el código NUEVO de Nuvio la necesita para compilar (error "Unresolved reference"); eso se anota en la sección "Devueltos" del registro.
- Si Nuvio edita justo la zona donde Gracie quitó algo, saldrá un choque `<<<<<<<`: resuélvelo dejando lo quitado fuera.
- Paso final, antes de entregar: por cada nombre de `ELIMINADO-GRACIE.md`, `grep -w NOMBRE` en la rama nueva. Si aparece y nadie lo usa, bórralo. Los archivos enteros de la tabla no deben existir.
- Si quitas algo nuevo en una actualización, añádelo al registro (mismo formato: nombre · archivo · versión).

## Cómo trabajar sobre la rama (no main)
- **Sort Uploads solo corre solo en `main`.** Para la rama: sube el ZIP a `0-sort-uploads/` de la rama, y lanza a mano Actions → Sort Uploads → elige la rama. Luego se lanza solo el release de esa rama.
- Un ZIP con **una sola carpeta en la raíz que no existe en el repo** (ej. `gracie-nuvio/`) pierde esa carpeta (cree que es un envoltorio). Solución: un `ROUTES.txt` suelto en la raíz del ZIP.
- Un archivo nuevo en la raíz del repo también necesita `ROUTES.txt`.
- Choques: un grupo de 3 a 5 archivos por chat, primero los pequeños. Lee solo las partes marcadas (`<<<<<<< GRACIE`, `||||||| NUVIO-vieja`, `>>>>>>> NUVIO-nueva`). No supongas el contenido de archivos que no tengas: pídelos.
- Mientras dure la actualización no se suben otros cambios a `main`.

## Descargas por torrent (P2P): motor compartido y tiempos de espera
- `P2pDownloadEngineHost.kt` (solo de Gracie, `androidMain/.../downloads/`): un único `NuvioEngine` de descargas que se queda vivo 90 s tras la última descarga (DHT/peers calientes) y se descarta si una descarga falla. Sustituye al motor nuevo por descarga y al candado `p2pDownloadLock`.
- Antes `addMagnet`/`prepareStream` no tenían límite: un torrent sin peers dejaba «Descargando 0 B» para siempre y bloqueaba el candado global (ni el primer capítulo ni la temporada avanzaban). Ahora cada paso tiene 90 s y falla (el planificador reintenta hasta 4 veces).
- `AndroidDownloadTransfer.kt` (`transferAndroidP2pDownload`) es de Nuvio con cambios de Gracie. Si Nuvio lo toca, conservar: uso de `P2pDownloadEngineHost.run/ensureTorrent`, los timeouts, y los logs con la etiqueta `NuvioDownloadP2P`.
- `AndroidDownloadScheduler.execute`: los subtítulos se bajan en paralelo con el vídeo (antes retrasaban el inicio hasta ~25 s).
- `DownloadsRepository.buildFileName`: en torrents usa la extensión del nombre real (`behaviorHints.filename`) en vez de `.mp4` fijo.
- Para depurar un torrent que no baja: `adb logcat -s NuvioDownloadP2P` (muestra metadatos, peers, velocidad y reconexiones).

## Qué pasó en 1.1.0-beta.2 → 1.1.0-beta.4
- 31 choques de texto en 4 grupos (config, app, AutoSync ×3), resueltos en entregas v02 a v07; revisión final en v08.
- **Audio sync unificado (v09):** se borró la carpeta `features/player/audiosync/` de Gracie (23 archivos). Ahora solo existe el sistema de Nuvio (`features/audiosync/`), también para ExoPlayer: `AutoSyncPlayerCoordinator.android` usa `AudioSyncFallback.forExoPlayer(...)` (puede ser null si el ajuste está apagado). `AutoSyncExtractorsFactory` ya no añade su propia copia de audio: `PlayerEngine.android` ya la añade con `AudioSyncTaps`. Si la carpeta `player/audiosync` reaparece tras Update Nuvio, es vieja: bórrala.
- **Trampa de textos:** Nuvio y Gracie tienen cada uno un `audio_sync_strings.xml` (mismo nombre, distinto contenido). El workflow se quedó con el de Gracie y se perdieron los `audio_sync_setting_*`, `audio_sync_model_*`, `audio_sync_sampling_*` y `licenses_attributions_audio_sync_*` de Nuvio. Se recrearon en `audio_sync_nuvio_strings.xml` (values y values-es). Tras cada actualización compara los `Res.string.X` usados con los definidos.
- Seek Preview: no reapareció. Idiomas: sin `uk`/`zh` nuevos.
- Se devolvió `showFileSizeBadgesSnapshot` (la usa usenet).

## Qué pasó en 1.1.0-beta.10 → 1.1.0-beta.11
- 2 choques, ambos de idiomas (`AppLanguage.kt`, `locale_config.xml`): se dejan solo `en` y `es`.
- Nuvio añadió `values-sl` y el workflow lo trajo: se borró. El arreglo del workflow (no traer idiomas nuevos) se entregó aparte.
- Tests nuevos de Nuvio usaban `setTorboxApiKey` (quitado): ahora usan `setProviderApiKey("torbox", …)`.

## Qué pasó en 1.1.0-beta.12 → 1.1.0-beta.13
- 4 choques, todos en `values-es` (`strings.xml`, `autosync_toast_strings.xml`): Nuvio añadió muchas traducciones al español. Regla usada: entran las nuevas y, si la clave ya existía, gana el texto de Gracie.
- **Trampa:** además de los choques, el workflow dejó 43 claves repetidas FUERA de las marcas (rompen la compilación). Comprueba siempre claves repetidas en `values-es` contando todos los XML.
- Código de Nuvio (`PlayerEngine.android.kt`, `DetailActionButtons.kt`, `DetailFloatingHeader.kt`) entró sin choques.
- **Subtítulo al cambiar de decodificador** (`PlayerEngine.android.kt`, `addonSubtitleToReattach`): el `.also` va sobre el controlador ya envuelto por `autoSyncCoordinator.wrap`, y sin líneas guardadas (libass o aún cargando) llama a `setSubtitleUriWithRestoredAutoSync`. Si Nuvio toca esa zona, conservarlo.
