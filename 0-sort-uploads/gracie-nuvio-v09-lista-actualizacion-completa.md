# Lista — gracie-nuvio (v09)

## Proyecto
- App Android Kotlin Multiplatform (Compose), fork de Nuvio. `BASE-NUVIO.txt` = 1.1.0-beta.9 en la rama `actualizacion-1.1.0-beta.9` (PR #13); en `main` sigue beta.7 hasta fusionar. APP del ZIP = `nuvio`.
- AutoSync: `composeApp/src/commonMain/kotlin/com/nuvio/app/features/subtitlesync/` (`AutoSyncTimelineRetime.kt` = retimer). Audio/voz: `androidMain/.../features/player/audiosync/` (`AudioSyncFallback.kt` = puente y píldora; `AudioSubtitleSyncController.kt` = motor; `SubtitleCandidatePool.kt` = prueba otros subtítulos). Coordinadores: `AutoSyncMpvCoordinator.kt`, `AutoSyncPlayerCoordinator.android.kt`.
- Textos: `composeResources/values/` y `values-es/` (solo esos idiomas son de Gracie).
- No hay compilador Kotlin en el entorno de Claude: lo único que compila es el release de ella. Sort Uploads en rama: subir el ZIP a `0-sort-uploads/` DE LA RAMA y lanzar Sort Uploads a mano eligiendo la rama.
- Leer `gracie-nuvio/NOTAS-ACTUALIZACION.md` y `ELIMINADO-GRACIE.md` (en la rama).

## Hecho
- v01 deriva del retimer (ajuste lineal robusto; `fitDriftTransform`, `reseedWithFit`, `finishDelayOnly`, `correctActivityDrift`).
- v02 textos cortos de la píldora (23 textos, en y es).
- v03 aviso "Subtítulo cambiado por uno mejor" también con audio (`AudioSyncFallback.replaceSubtitle`).
- v04 idioma de subtítulo recordado (`PlayerRememberedSubtitleLanguage.kt`, `PlayerScreenRuntimeUi.kt`, `PlayerScreenRuntimeTrackActions.kt`, test).
- v05 aviso "Resincronizado" solo si salto ≥3 s y ≥2 min desde el último (`notifyAdjusted`).
- v06 revisión de subtítulos, 1.ª pasada (sin cambios).
- v07 y v08 (grupos 1 y 2 de la actualización) incluidos de nuevo en v09.
- **v09 `gracie-nuvio-v09-chore-actualizacion-completa.zip` (40 archivos) = TODO lo pendiente respecto a la rama beta.9 en un solo ZIP:**
  - Grupo 1 y 2 (v07/v08) + v01, v02, v03, v05 tal cual (en la rama esos archivos eran idénticos a main) + v04 reaplicado sobre el `PlayerScreenRuntimeUi.kt` nuevo (2 líneas).
  - Grupo 3: `WatchingPolicies` (visto solo si `isEnded`; `completionFraction` se acepta y se ignora), `WatchingActions` (limpieza de caché + `isEpisodicType`), `PlayerScreenRuntimePlaybackActions` (6 choques: tope 79 % si no terminó, último avance bueno, y lo nuevo de Nuvio: sesión de scrobble, pausa/stop, `currentContentEndPercent`), `PlayerEngine.android` (`withFractionResumeHold` + `PlaybackDiskCache`).
  - Grupo 4: `EpisodeWatchedActionSheet`, `MetaDetailsScreen` (descargar temporada + revisionado), `ProfileEditScreen` (versión de Nuvio con `selectedColorHex`), `TraktLibraryRepository` (solo `isCurrent`; `currentListTabs` sigue quitado).
  - Grupo 5: `StreamsRepository`, `PlayerStreamsRepository` (badges de Nuvio + `connectionFit` de Gracie), `values/strings.xml` (unión), `values-b+zh+Hant/strings.xml` (lado Gracie).
  - 48 textos nuevos de Nuvio traducidos en `values-es/strings.xml`. 6 textos que se perdieron en la mezcla recreados (en y es): `cw_airs_today_short`, `cw_airs_tomorrow_short`, plural `cw_airs_in_days_short`, `cw_airs_date_short`, `player_torrent_connecting_peers`, `settings_content_discovery_section_home` (su redacción original de Nuvio no se pudo ver: están deducidos del uso).
  - Tests ajustados a la regla de Gracie: `WatchProgressRulesTest`, `LocalCompletionThresholdTest`, `WatchingPoliciesTest`.
  - Extra (revisión de subtítulos): `SubtitleFileCache.kt` recortaba el nombre a 100 caracteres y podía cortar la extensión; ahora recorta 90 y añade la extensión después.

## Pendiente (en este orden)
1. Ella: subir el ZIP v09 a la rama, compilar. Si falla, pedir la línea roja.
2. Ella: fusionar el PR #13 a main cuando compile y se pruebe. Después poner `BASE-NUVIO.txt` ya está en beta.9 (viene de la rama).
3. Confirmar que el cambio al mejor subtítulo ocurre con subtítulos malos (ver v03). Si no cambia, pedir el registro de AudioSync: líneas `testing N other es subtitles against the audio` y `SWITCHING subtitle`. Condiciones: solo mientras no está confirmado (`model == null || estimated`), mismo idioma, máx. 12 (`MAX_ALTERNATIVES`).
4. Resync continuo: v05 solo silenció el aviso. Si sigue desfasándose, pedir registro y buscar `jump detected … moved=`.
5. Revisión de subtítulos (resto): leer completos `PlayerSubtitleCueParser.kt`, `SubtitleCandidatePool.kt` y `PlayerSidecarSubtitles.kt` (esta sesión solo se leyó su inicio).

## Hallazgos
- `SubtitleCharsetDetector.kt` (leído completo): sin bugs; con pista "es" usa windows-1252 solo si no es UTF-8. Aún contiene `normalizeToUtf8` (ELIMINADO-GRACIE v08 lo lista como quitado; lo usa código de Nuvio o quedó): no tocado.
- `NOTAS-ACTUALIZACION.md` dice que `features/player/audiosync/` se borró en beta.4, pero la carpeta existe y es la que usan v03/v05. Notas desactualizadas.
- El ajuste "Umbral de visto" de Nuvio (Simkl) no cambia la regla local de Gracie.
- `autosync_retry_*` sin uso; `AddonSubtitleLoader` con límite de 10 s por addon (si falta el español, subirlo).
- Un archivo `lib-nuvio-engine-android-0.1.9.aar` reemplazó al 0.1.7 en la rama; el build toma `lib-*.aar` solo. Si en `main` queda el 0.1.7 tras fusionar, borrarlo (dos motores duplican clases).
- Nuvio dejó sin uso `transferTorrentDownload` (queda a propósito, ver v08).

## Decisiones y suposiciones
- v09: `isProgressComplete` = solo `isEnded` (regla Gracie). Idioma chino tradicional: se dejó el lado de Gracie.
- v01: deriva mínima 150 ms, ajuste ≥20 % mejor, ≥10 anclas, tramo ≥2 min, escala 0.94–1.06. v04: clave reservada `__last_subtitle_language__`.

## Verificación
- v09: sin marcas de choque; llaves/paréntesis balanceados en los archivos .kt cambiados; todos los XML parsean y sin claves duplicadas; todo `Res.string/plurals` usado está definido; `expect`/`actual` de `PlatformPlayerSurface` con los mismos parámetros; búsqueda de llamadas a firmas cambiadas sin hallazgos; ZIP revisado con `unzip -l` (40 archivos, rutas completas, nada prohibido). NO verificado: compilación Kotlin, tests ejecutados, uso en el teléfono.
- Ella debe probar: que compile; ver un capítulo y salirse cerca del final (no debe quedar como visto); descargar temporada; crear perfil; píldora y cambio de idioma (v02/v04/v05); película larga de otro fps (v01).

## Para retomar
- Si no compila, lo más probable: `PlayerScreenRuntimePlaybackActions.kt` (fusión de scrobble), `PlayerRememberedSubtitleLanguage.kt` (v04), `fitDriftTransform`/`reseedWithFit` (v01), y los 6 textos recreados.
- Siguiente paso: resultado del release; luego Pendiente #3–#5.
