# Lista — AutoSync (gracie-nuvio)

## Hecho
- v01 `gracie-nuvio-v01-fix-autosync-401.zip`: descarga de subtítulos para AutoSync con el identificador de navegador del reproductor; si el servidor responde 401/403/428 se reintenta una vez con `NuvioPlayer/1.0`. El aviso de error ahora muestra servidor, `www-authenticate` y el inicio de la respuesta.

## Pendiente (en orden)
1. Probar v01: si OpenSubtitles (dl.opensubtitles.org) ya no da 401. Si sigue, pasar la línea `selected subtitle download failed: HTTP ...` completa (trae servidor y respuesta) y buscar la causa real.
2. `9.vtt` (OpenSubtitles DVDRip, descargado) lo rechaza AutoSync: `activityMargin=0.005<0.008`, `activityScore=0.9377`, `hit=0.215`, la semilla `scale=0.999 intercept=-3000ms` no cambió al refinar. Su primera línea real "Galería Zenith..." (6.02 s) no está en la referencia. Falta saber por qué el margen es tan bajo y si se puede aceptar sin dar falsos positivos.

## Para retomar
- Archivos tocados en v01: `composeApp/src/androidMain/kotlin/com/nuvio/app/features/autosync/AutoSyncPlatform.android.kt` (User-Agent + reintento) y `composeApp/src/commonMain/kotlin/com/nuvio/app/features/autosync/AutomaticSubtitleSync.kt` (aviso del error, función `downloadSubtitleTextWithSingle429Retry`).
- Suposición: el 401 viene del identificador `Nuvio/versión` que usa el cliente de addons. No se pudo confirmar (sin red); por eso el aviso nuevo.
- Las Descargas (`DownloadSubtitles.kt`) usan la misma función HTTP, así que también envían ahora el identificador de navegador.
- Para la parte 2, buscar `activityMargin` y `0.008` en `features/autosync/`.
- Referencia del video (pista `mkv-cues:3`): 806 cues; "OH, MY GOD." en 34.643 s.
- Observación (no pedida): el archivo de log mezcla sesiones que corren a la vez (líneas cortadas como `[+717ms]=== Nuvio...`). No se tocó.
