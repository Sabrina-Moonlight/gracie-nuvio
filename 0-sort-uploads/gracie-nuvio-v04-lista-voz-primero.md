# Lista — gracie-nuvio (v04)

## Proyecto
- App Android de streaming (Kotlin Multiplatform / Compose), fork de Nuvio. Versión base Nuvio: `1.1.0-beta.9` (`BASE-NUVIO.txt`).
- Solo existen idiomas `values` (inglés) y `values-es`. Textos en `composeApp/src/commonMain/composeResources/`.
- AutoSync: `composeApp/src/commonMain/kotlin/com/nuvio/app/features/subtitlesync/` (lógica) y `.../androidMain/.../subtitlesync/` (coordinador Android). Burbuja/píldora: `subtitlesync/bubble/AutoSyncBubbleToast.kt`.
- Selección automática de subtítulos: `commonMain/.../features/player/PlayerScreenRuntimeTrackActions.kt` (`refreshTracks`, `restorePersistedTrackPreferenceIfNeeded`, `tryAutoSelectPreferredSubtitleFromAvailableTracks`), efectos en `PlayerScreenRuntimeEffects.kt`, enlace con AutoSync en `PlayerRuntimeAutoSync.kt`.
- No hay compilador de Kotlin ni Gradle en mi entorno: la prueba real es el release.

## Hecho
- **v01 `gracie-nuvio-v01-fix-quitar-chulito.zip`**: quitado el carácter "✓" de los textos `autosync_toast_synced`, `autosync_label_synced`, `player_audio_sync_synced` y `player_audio_sync_synced_rate` (en `values` y `values-es`). Verificado: `grep "✓"` ya no encuentra nada en recursos; los 5 XML se parsean bien; ningún código ni test usa esos textos literales.

- **v02 `gracie-nuvio-v02-fix-subtitulos-idioma.zip`** (solo `PlayerScreenRuntimeTrackActions.kt`): (a) arreglado A.1 y A.2: la restauración ya no se bloquea con torrents (`|p2p`) ni sin red; (b) A.4: si no hay subtítulo exacto del idioma de Ajustes, se usa la variante (`es`↔`es-419`, `pt`↔`pt-br`), con nueva función `sameBaseLanguage`. Verificado: llaves/paréntesis balanceados, relectura de las ediciones, `isNetworkOffline` y `normalizeLanguageCode` existen en el mismo paquete. NO compilado ni probado en teléfono.

- **v03 `gracie-nuvio-v03-fix-subtitulo-adelantado.zip`** (solo `androidMain/.../audiosync/SubtitleAudioAligner.kt`): `DETECTOR_BIAS_MS` de 100.0 a 0.0. Ese valor se restaba del desfase en el afinado por audio (`AsrSyncEngine.fineTune`, `AudioSyncTracker`), adelantando el subtítulo ~100 ms respecto a la voz. Verificado: único uso de la constante son valores por defecto y `AudioSyncTracker.kt:401` (usa la misma constante, queda coherente); ninguna prueba la usa. NO probado en teléfono. Si aún sale adelantado: poner valor negativo (p. ej. -50.0) en esa constante; si sale tarde, subirlo.
- **v04 `gracie-nuvio-v04-feat-voz-primero.zip`** (solo `androidMain/.../audiosync/AudioSubtitleSyncController.kt`): AutoSync lento. Flujo leído: `AutoSyncPlayerCoordinator.start` ya manda el subtítulo elegido directo a la voz cuando el sincronizado por audio está activo (`audioFallback.takeOver`). Lo que lo frenaba: `startSession` lanzaba a la vez `startPool` (descargar y probar hasta 12 subtítulos alternativos + referencias en inglés) y `startRecognition`, compitiendo por red y CPU. Ahora `startPoolWhenDue` espera: la prueba de otros subtítulos solo empieza si la voz no puede trabajar (`recognizerUnavailable/Failed`, `noUsableReference`) o pasan `POOL_DEFER_MS` = 60 s sin confirmar; `updatePool` la dispara cuando toca. Verificado: llaves y paréntesis balanceados, los 3 usos de `startPool` migrados, `sessionStartedAtMs` se fija antes de la primera llamada. NO compilado ni probado en teléfono. Si 60 s es mucho/poco, cambiar `POOL_DEFER_MS`.
  - Sin tocar (posible lentitud restante): `maybeSampleSpots` (muestrea la película en paralelo) y, con subtítulos NO ingleses, la voz necesita una referencia en inglés (descarga en `bridgeReferences`); eso es parte de la voz y sigue igual.

## Pendiente (en este orden)
1. Si tras v02 aún hay capítulos sin subtítulo automático: pedir el resultado y revisar Hallazgos A.3, A.5, A.6.
2. (Parte 3 hecha en v03, falta su prueba). Si persiste el adelanto, revisar también el ajuste manual de retraso y la latencia de audio Bluetooth. Pistas originales: `AutoSyncPlayerCoordinator.android.kt`, `AutoSyncTimelineRetime.kt`, `AutoSyncTimelineTimeMapper.kt` y cómo se aplica `subtitleDelayMs` en `PlayerEngine.android.kt`; ver si la latencia de audio/ExoPlayer o el redondeo del desfase explica el adelanto constante).

## Hallazgos
**A. (A.1, A.2 y A.4 ya arreglados en v02) Por qué puede fallar la elección automática del idioma (leído, no modificado aún):**
1. `restorePersistedTrackPreferenceIfNeeded` (rama ADDON) compara `autoFetchedAddonSubtitlesForKey != fetchKey`, pero el efecto que busca subtítulos guarda `"$fetchKey|p2p"` cuando el stream es torrent. Nunca coinciden → la función devuelve `false` para siempre → `refreshTracks` no llega a `tryAutoSelectPreferredSubtitleFromAvailableTracks`. Pasa solo si el contenido ya tiene un subtítulo de addon guardado y el stream es torrent. Arreglo mínimo: aceptar también `"$fetchKey|p2p"`.
2. Sin red, esa clave nunca se pone y ocurre lo mismo (bloqueo en la misma línea).
3. Un subtítulo guardado a mano para la serie manda sobre el idioma de Ajustes en todos los capítulos (`findPersistedAddonSubtitle` cae a "primero del mismo idioma"). Y el idioma de la última elección manual va primero (`PlayerRememberedSubtitleLanguage.kt`). Si ella eligió a mano otro idioma una vez, ese gana. Decidir con ella si quiere que Ajustes mande siempre.
4. `matchesNormalizedLanguage` (`PlayerSubtitleMatching.kt`): si el ajuste es `es`, un subtítulo `es-419` (Latino) NO coincide, y viceversa. Si sus addons dan sobre todo "Latino" y el ajuste es "Español", no se elige nada. Confirmar qué opción tiene en Ajustes.
5. `AutoSyncPlayerEngineController.selectSubtitleTrack/clear*` cancelan la corrida de AutoSync; `disableAutomaticSubtitleSelection()` llama `selectSubtitleTrack(-1)`. Si se ejecuta mientras AutoSync trabaja, se pierde el subtítulo. No confirmado que ocurra.
6. `claimStartupRun` permite una sola corrida de AutoSync por reproducción; si falla, no hay segundo intento automático (queda el adjuntado sin sincronizar).
- La gotita verde de la píldora dibuja su propio check animado (`drawDroplet`, `AutoSyncBubbleToast.kt`). NO se tocó: ella pidió quitar el chulo del texto.

## Decisiones y suposiciones
- Se interpretó "chulito del texto de la píldora" como el carácter ✓ de los textos (burbuja, chip del panel de subtítulos y aviso de AudioSync). No se quitó el ✓ de `PosterCustomizationSettingsPage.kt` (no es de AutoSync).
- Número de entrega `v01` por defecto (ella no dio el anterior).

## Verificación
- Hecha: grep, parseo XML, `unzip -l`.
- Falta que ella pruebe: ver abajo en "Para retomar".

## Para retomar
- Probar v01: sincronizar un subtítulo y mirar la píldora y el chip "Autosync" en el panel de subtítulos: no debe aparecer "✓" en el texto.
- Siguiente paso exacto: pedirle a ella (1) qué idioma tiene en Ajustes de subtítulos (¿Español, Latino o Inglés?), (2) si el capítulo es torrent o enlace directo, (3) si ya había elegido un subtítulo a mano en esa serie. Con eso, aplicar Hallazgos A.1, A.2 y A.4 en `PlayerScreenRuntimeTrackActions.kt` y `PlayerSubtitleMatching.kt`, un cambio pequeño por entrega.
- Trampas: `BASE-NUVIO.txt` y `ELIMINADO-GRACIE.md` (en `gracie-nuvio/`) existen; no devolver lo que Gracie quitó.
