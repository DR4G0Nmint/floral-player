package com.dragon.floral.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** App language choice. AUTO picks the language from the internet location. */
enum class AppLanguage { AUTO, ENGLISH, SPANISH_MX }

/**
 * Small runtime translator. English text is the key; when the app language is
 * Spanish (Mexico), [t] and [f] return the Mexican Spanish text.
 *
 * [selected] and [detectedCountry] are Compose states, so every screen that
 * calls [t] or [f] recomposes as soon as the language changes.
 */
object Loc {

    var selected: AppLanguage by mutableStateOf(AppLanguage.AUTO)
        private set

    var detectedCountry: String? by mutableStateOf(null)
        private set

    val isSpanish: Boolean
        get() = when (selected) {
            AppLanguage.ENGLISH -> false
            AppLanguage.SPANISH_MX -> true
            AppLanguage.AUTO -> {
                val country = detectedCountry?.uppercase(Locale.ROOT)
                if (country != null) {
                    country == "MX"
                } else {
                    // No location yet (first launch offline): follow the phone.
                    Locale.getDefault().language == "es"
                }
            }
        }

    /** Translates one English string. Unknown strings stay in English. */
    fun t(english: String): String = if (isSpanish) esMx[english] ?: english else english

    /** Translates a format string and fills its placeholders. */
    fun f(english: String, vararg args: Any?): String {
        val locale = if (isSpanish) Locale.forLanguageTag("es-MX") else Locale.US
        return try {
            String.format(locale, t(english), *args)
        } catch (e: Exception) {
            t(english)
        }
    }

    /** Loads the saved language and the cached country. Call before the UI. */
    fun init(context: Context) {
        val prefs = AppPreferences(context.applicationContext)
        selected = prefs.language()
        detectedCountry = prefs.detectedCountry()
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        selected = language
        AppPreferences(context.applicationContext).setLanguage(language)
    }

    /**
     * Finds the country of the internet connection and stores it.
     * The result is cached for one day, so this does not hit the network on
     * every launch. It only updates the state; nothing is downloaded.
     */
    suspend fun refreshCountry(context: Context) {
        val prefs = AppPreferences(context.applicationContext)
        val now = System.currentTimeMillis()
        val cached = prefs.detectedCountry()
        if (cached != null && now - prefs.detectedCountryAtMs() < DAY_MS) {
            detectedCountry = cached
            return
        }
        val country = withContext(Dispatchers.IO) { fetchCountry() }
        if (!country.isNullOrBlank()) {
            prefs.setDetectedCountry(country, now)
            detectedCountry = country
        }
    }

    private fun fetchCountry(): String? {
        val endpoints = listOf(
            "https://ipinfo.io/country",
            "https://ipapi.co/country/",
        )
        for (url in endpoints) {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                conn.setRequestProperty("Accept", "text/plain")
                if (conn.responseCode !in 200..299) continue
                val text = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                val code = text.take(2).uppercase(Locale.ROOT)
                if (code.length == 2 && code.all { it in 'A'..'Z' }) return code
            } catch (_: Exception) {
                // Try the next service.
            }
        }
        return null
    }

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    private val esMx: Map<String, String> = mapOf(
        // ---- Common ----
        "Cancel" to "Cancelar",
        "Save" to "Guardar",
        "Done" to "Listo",
        "OK" to "Aceptar",
        "Delete" to "Eliminar",
        "Clear" to "Borrar",
        "Import" to "Importar",
        "Title" to "Título",
        "Artist" to "Artista",
        "Album" to "Álbum",
        "Unknown artist" to "Artista desconocido",
        "Untitled" to "Sin título",
        "Nothing playing" to "Nada reproduciéndose",
        "Play" to "Reproducir",
        "Pause" to "Pausar",
        "Previous track" to "Canción anterior",
        "Next track" to "Siguiente canción",
        "Favorite" to "Favorita",
        "Add to favorites" to "Añadir a favoritas",
        "Remove from favorites" to "Quitar de favoritas",
        "Open now playing" to "Abrir reproducción",
        "Selected" to "Seleccionado",
        "Active" to "Activo",
        "Import music" to "Importar música",
        "Import from YouTube" to "Importar desde YouTube",
        "Rescan library" to "Volver a escanear biblioteca",
        "Detect song info" to "Detectar datos de la canción",
        "Change artwork" to "Cambiar portada",
        "Set artwork" to "Poner portada",
        "Remove custom artwork" to "Quitar portada personalizada",
        "Add to playlist" to "Añadir a playlist",
        "Remove from playlist" to "Quitar de la playlist",
        "Play next" to "Reproducir después",
        "Add to queue" to "Añadir a la cola",
        "Playback position" to "Posición de reproducción",
        "Nothing up next" to "No hay nada a continuación",
        "Tracks after the current song will show up here." to "Las canciones después de la actual aparecerán aquí.",
        "Up next" to "A continuación",
        "Up next · %d" to "A continuación · %d",
        "Lyrics" to "Letra",
        "Edit song info" to "Editar datos de la canción",
        "Set your name" to "Pon tu nombre",
        "Your name" to "Tu nombre",
        "Name or nickname" to "Nombre o apodo",
        "Play %s" to "Reproducir %s",
        "%s · %s" to "%s · %s",

        // ---- Tabs and boot ----
        "Home" to "Inicio",
        "Library" to "Biblioteca",
        "Settings" to "Ajustes",
        "What should Floral call you?" to "¿Cómo quieres que Floral te llame?",
        "Skip" to "Omitir",
        "Allow \"Full screen alerts\" for Floral so the always-on player can open when the screen turns off." to
            "Permite \"Alertas de pantalla completa\" para Floral para que el reproductor siempre activo se abra cuando se apague la pantalla.",
        "Checking for updates" to "Buscando actualizaciones",
        "Downloading update" to "Descargando actualización",
        "Applying update" to "Aplicando actualización",
        "Installing update" to "Instalando actualización",
        "Update failed" to "No se pudo actualizar",

        // ---- Home ----
        "Good morning" to "Buenos días",
        "Good afternoon" to "Buenas tardes",
        "Good evening" to "Buenas noches",
        "Still up" to "¿Sigues despierto?",
        "Gathering your music…" to "Reuniendo tu música…",
        "No music yet" to "Aún no hay música",
        "1 song" to "1 canción",
        "%d songs" to "%d canciones",
        "%s · %d played recently" to "%s · %d reproducidas recientemente",
        "Recently played" to "Reproducidas recientemente",
        "%d of %d" to "%d de %d",
        "Most played" to "Más reproducidas",
        "Your favorites in heavy rotation" to "Tus favoritas que más suenan",
        "1 play" to "1 reproducción",
        "%d plays" to "%d reproducciones",
        "Favorites" to "Favoritas",
        "%d saved" to "%d guardadas",
        "Recently added" to "Añadidas recientemente",
        "Newest songs first" to "Primero las más nuevas",
        "Small update %s · Full APK %s" to "Actualización pequeña %s · APK completo %s",
        "Full update %s" to "Actualización completa %s",
        "Floral %s is ready" to "Floral %s está lista",
        "Updating…" to "Actualizando…",
        "Update now" to "Actualizar ahora",
        "Details" to "Detalles",
        "Later" to "Después",
        "CONTINUE" to "CONTINUAR",
        "All songs" to "Todas las canciones",
        "Welcome to Floral" to "Bienvenido a Floral",
        "Bring in your own Opus, MP3 or WAV files, or import a YouTube playlist as Opus. Your songs, lyrics and recent plays will show up here." to
            "Trae tus propios archivos Opus, MP3 o WAV, o importa una playlist de YouTube como Opus. Tus canciones, letras y reproducciones recientes aparecerán aquí.",
        "Nothing played yet" to "Aún no has reproducido nada",
        "Play any song and it will show up in Recently played and Most played." to
            "Reproduce cualquier canción y aparecerá en Reproducidas recientemente y Más reproducidas.",
        "Browse library" to "Explorar biblioteca",
        "Just now" to "Ahora mismo",
        "%dm ago" to "hace %d min",
        "%dh ago" to "hace %d h",
        "%dd ago" to "hace %d d",
        "%dmo ago" to "hace %d meses",

        // ---- Settings ----
        "FLORAL SETTINGS" to "AJUSTES DE FLORAL",
        "Updates, always-on display, feedback and help." to "Actualizaciones, pantalla siempre activa, comentarios y ayuda.",
        "Updates" to "Actualizaciones",
        "Updates never download by themselves. Floral tells you when one is ready." to
            "Las actualizaciones nunca se descargan solas. Floral te avisa cuando hay una lista.",
        "Version %s is ready" to "La versión %s está lista",
        "Small patch: %s\nFull APK: %s" to "Parche pequeño: %s\nAPK completo: %s",
        "Full APK: %s" to "APK completo: %s",
        "Update now · %s" to "Actualizar ahora · %s",
        "Check again" to "Comprobar otra vez",
        "Check for updates" to "Buscar actualizaciones",
        "Always-on display brightness" to "Brillo de la pantalla siempre activa",
        "Auto follows the light around you and the time of day: dim at night and in the dark, brighter in daylight." to
            "Automático sigue la luz a tu alrededor y la hora del día: tenue de noche y en la oscuridad, más brillante de día.",
        "Haptics" to "Vibración",
        "Touch feedback" to "Vibración al tocar",
        "A small vibration when you tap buttons and songs." to "Una vibración corta al tocar botones y canciones.",
        "Personal" to "Personal",
        "Name: %s" to "Nombre: %s",
        "How Floral greets you on Home" to "Cómo te saluda Floral en Inicio",
        "Listening history" to "Historial de escucha",
        "No songs played yet" to "Aún no has reproducido canciones",
        "%d songs in your history" to "%d canciones en tu historial",
        "Help and tutorial" to "Ayuda y tutorial",
        "Learn how import, lyrics, gestures and the always-on display work. Open it again any time." to
            "Aprende cómo funcionan la importación, la letra, los gestos y la pantalla siempre activa. Ábrelo otra vez cuando quieras.",
        "Open help and tutorial" to "Abrir ayuda y tutorial",
        "About" to "Acerca de",
        "Enter a name." to "Escribe un nombre.",
        "Clear listening history?" to "¿Borrar el historial de escucha?",
        "Recently played and Most played will be reset. Your music, playlists and favorites stay." to
            "Se reiniciarán Reproducidas recientemente y Más reproducidas. Tu música, playlists y favoritas se conservan.",
        "Language" to "Idioma",
        "Auto (by location)" to "Automático (según ubicación)",
        "English" to "Inglés",
        "Español (México)" to "Español (México)",
        "Picks Spanish (Mexico) when your internet location is in Mexico. You can change it any time." to
            "Elige español (México) si tu ubicación de internet está en México. Puedes cambiarlo cuando quieras.",
        "Detected location: %s" to "Ubicación detectada: %s",
        "Detected location: unknown" to "Ubicación detectada: desconocida",

        // ---- Help ----
        "HELP & TUTORIAL" to "AYUDA Y TUTORIAL",
        "How Floral works" to "Cómo funciona Floral",
        "Close help" to "Cerrar ayuda",
        "Start using Floral" to "Empezar a usar Floral",
        "Your library" to "Tu biblioteca",
        "Import music from the + button or the Home page. Floral copies Opus, MP3 and WAV files into its own folder, so the library stays clean." to
            "Importa música con el botón + o desde la página de Inicio. Floral copia los archivos Opus, MP3 y WAV a su propia carpeta para mantener la biblioteca ordenada.",
        "Every song can have a small pack file beside it with lyrics, artwork and song info. Search looks in titles, artists, albums and file names." to
            "Cada canción puede tener un pequeño archivo de paquete con la letra, la portada y los datos. La búsqueda revisa títulos, artistas, álbumes y nombres de archivo.",
        "The heart button saves favorites. Playlists live under the Playlists filter in the Library tab." to
            "El botón de corazón guarda favoritas. Las playlists están en el filtro Playlists de la pestaña Biblioteca.",
        "Open the + menu and pick “Import YouTube playlist”. Paste a playlist or video link." to
            "Abre el menú + y elige “Importar playlist de YouTube”. Pega un enlace de playlist o de video.",
        "Floral downloads only the audio stream and keeps it as Opus, so files stay small and play well." to
            "Floral descarga solo el audio y lo guarda como Opus, así los archivos pesan poco y se reproducen bien.",
        "You can close the progress dialog and keep using the app. A notice at the top shows the import until it finishes." to
            "Puedes cerrar el cuadro de progreso y seguir usando la app. Un aviso arriba muestra la importación hasta que termina.",
        "Open Now Playing, then the Lyrics panel. Fetch lyrics online, import an LRC file, or write your own." to
            "Abre Reproduciendo y luego el panel de Letra. Busca la letra en línea, importa un archivo LRC o escríbela tú.",
        "Tap any synced line to jump to that part of the song." to
            "Toca cualquier línea sincronizada para saltar a esa parte de la canción.",
        "If lines show too early or too late, open the lyrics menu and pick “Lyrics offset…”. The offset is saved for that song and also works on the always-on screen." to
            "Si las líneas salen muy pronto o muy tarde, abre el menú de letra y elige “Desfase de letra…”. El desfase se guarda para esa canción y también funciona en la pantalla siempre activa.",
        "Saved lyrics and song info are written into the song pack. On Opus files they are also embedded in the file tags." to
            "La letra y los datos guardados se escriben en el paquete de la canción. En archivos Opus también se incrustan en las etiquetas del archivo.",
        "Always-on display" to "Pantalla siempre activa",
        "When the screen turns off while music plays, Floral can show its own black always-on player with a dimmed cover, controls and lyrics." to
            "Cuando la pantalla se apaga mientras suena música, Floral puede mostrar su propio reproductor siempre activo en negro, con portada atenuada, controles y letra.",
        "Choose Auto, Low, Medium or High AOD brightness in Settings. Auto follows the light sensor and the time of day." to
            "Elige el brillo de la pantalla siempre activa en Ajustes: Automático, Bajo, Medio o Alto. Automático sigue el sensor de luz y la hora del día.",
        "On newer Android versions, pick Floral as the screen saver in system Display settings so the system starts Floral's AOD itself." to
            "En versiones nuevas de Android, elige Floral como protector de pantalla en los ajustes de Pantalla del sistema para que el sistema inicie la pantalla siempre activa de Floral.",
        "For reliable always-on playback, allow full-screen alerts, battery unrestricted use and notifications for Floral." to
            "Para una reproducción siempre activa confiable, permite alertas de pantalla completa, uso sin restricciones de batería y notificaciones para Floral.",
        "Swipe up on the always-on screen for lyrics, swipe down to hide them, swipe left or right for the next or previous song, and tap to wake Floral." to
            "En la pantalla siempre activa, desliza hacia arriba para la letra, hacia abajo para ocultarla, a los lados para la canción siguiente o anterior, y toca para despertar Floral.",
        "Gestures" to "Gestos",
        "In Now Playing, swipe the cover card left or right to change songs, or swipe it down to close the player." to
            "En Reproduciendo, desliza la tarjeta de la portada a la izquierda o derecha para cambiar de canción, o hacia abajo para cerrar el reproductor.",
        "In the Library, swipe a song's menu to play next, add to queue, add to a playlist, set artwork, detect song info or favorite it." to
            "En la Biblioteca, desliza el menú de una canción para reproducirla después, añadirla a la cola o a una playlist, ponerle portada, detectar sus datos o marcarla como favorita.",
        "Leave the app idle for 15 seconds while music plays to fade into the AMOLED idle screen. Swipe up there for lyrics and tap to wake." to
            "Deja la app sin tocar durante 15 segundos mientras suena música para pasar a la pantalla AMOLED de espera. Desliza hacia arriba para la letra y toca para despertar.",
        "Floral checks for updates in the background but never downloads them by itself." to
            "Floral busca actualizaciones en segundo plano, pero nunca las descarga por su cuenta.",
        "When a new version arrives, a notice appears on the Home page and a notification is sent. After that, the update stays in Settings." to
            "Cuando llega una versión nueva, aparece un aviso en Inicio y se envía una notificación. Después, la actualización se queda en Ajustes.",
        "Before downloading, Floral shows the size of the small patch and the full APK. Small patches download much faster and use less data." to
            "Antes de descargar, Floral muestra el tamaño del parche pequeño y del APK completo. Los parches pequeños se descargan mucho más rápido y usan menos datos.",

        // ---- Library ----
        "Recent" to "Reciente",
        "Last played" to "Última reproducción",
        "All" to "Todo",
        "Playlists" to "Playlists",
        "%d song matches “%s”" to "%d canción coincide con “%s”",
        "%d songs match “%s”" to "%d canciones coinciden con “%s”",
        "New playlist" to "Nueva playlist",
        "Playlist or video link" to "Enlace de playlist o video",
        "Floral saves the audio as Opus files in your library. You can close the progress dialog and keep using the app; a small notice at the top shows the import until it finishes." to
            "Floral guarda el audio como archivos Opus en tu biblioteca. Puedes cerrar el cuadro de progreso y seguir usando la app; un aviso arriba muestra la importación hasta que termina.",
        "Create" to "Crear",
        "Rename playlist" to "Renombrar playlist",
        "Rename" to "Renombrar",
        "Importing YouTube playlist" to "Importando playlist de YouTube",
        "About %s left" to "Quedan aprox. %s",
        "Song %d of %d" to "Canción %d de %d",
        "Keep Floral open until the import finishes." to "Mantén Floral abierto hasta que termine la importación.",
        "YouTube import failed" to "Falló la importación de YouTube",
        "YouTube import · %s" to "Importación de YouTube · %s",
        "View" to "Ver",
        "FLORAL LIBRARY" to "BIBLIOTECA DE FLORAL",
        "YouTube import in progress…" to "Importación de YouTube en curso…",
        "Import YouTube playlist" to "Importar playlist de YouTube",
        "Search library" to "Buscar en la biblioteca",
        "Library options" to "Opciones de la biblioteca",
        "Detecting songs…" to "Detectando canciones…",
        "Detect all songs" to "Detectar todas las canciones",
        "Your music" to "Tu música",
        "Hi, %s" to "Hola, %s",
        "Search songs, artists, albums, files" to "Buscar canciones, artistas, álbumes, archivos",
        "Close search" to "Cerrar búsqueda",
        "No songs yet" to "Aún no hay canciones",
        "Back to playlists" to "Volver a playlists",
        "Playlist options" to "Opciones de la playlist",
        "Delete playlist" to "Eliminar playlist",
        "Play all" to "Reproducir todo",
        "Options for %s" to "Opciones de %s",
        "Your library is quiet" to "Tu biblioteca está vacía",
        "Import Opus, MP3 or WAV files. Floral copies them into its own music folder and packs lyrics and artwork beside each song." to
            "Importa archivos Opus, MP3 o WAV. Floral los copia a su propia carpeta de música y guarda la letra y la portada junto a cada canción.",
        "No playlists yet" to "Aún no hay playlists",
        "Make a playlist, then add songs from any track menu." to
            "Crea una playlist y luego añade canciones desde el menú de cualquier pista.",
        "Open All and use a song’s menu to add it to “%s”." to
            "Abre Todo y usa el menú de una canción para añadirla a “%s”.",
        "No matches for “%s”" to "Sin resultados para “%s”",
        "No favorites yet" to "Aún no tienes favoritas",
        "Try a song title, artist, album or file name." to
            "Prueba con el título de una canción, artista, álbum o nombre de archivo.",
        "Use the heart on Now Playing or a track’s menu to save a favorite here." to
            "Usa el corazón en Reproduciendo o el menú de una pista para guardar una favorita aquí.",
        "Clear search" to "Limpiar búsqueda",
        "Show all songs" to "Ver todas las canciones",
        "Playlist name" to "Nombre de la playlist",
        "Use a new name that is not empty." to "Usa un nombre nuevo que no esté vacío.",
        "Delete playlist?" to "¿Eliminar playlist?",
        "“%s” will be removed. Your song files stay in the library." to
            "Se quitará “%s”. Tus archivos de canciones se quedan en la biblioteca.",
        "Choose a playlist for “%s”." to "Elige una playlist para “%s”.",
        "No playlists yet. Make one below." to "Aún no hay playlists. Crea una abajo.",
        "Create playlist and add" to "Crear playlist y añadir",
        "New playlist name" to "Nombre de la nueva playlist",

        // ---- Now Playing ----
        "Close now playing" to "Cerrar reproducción",
        "NOW PLAYING" to "REPRODUCIENDO",
        "Sleep timer" to "Temporizador",
        "Pauses in %s" to "Pausa en %s",
        "Stop playback after" to "Detener la reproducción después de",
        "Pause after this song" to "Pausar después de esta canción",
        "%d minutes" to "%d minutos",
        "Turn off timer" to "Apagar temporizador",
        "More options" to "Más opciones",
        "Swipe the cover to change songs · swipe down to close" to
            "Desliza la portada para cambiar de canción · desliza hacia abajo para cerrar",
        "Repeat all tracks" to "Repetir todas",
        "Repeat current track" to "Repetir la actual",
        "Repeat is off" to "Repetición apagada",
        "Shuffle is on" to "Aleatorio activado",
        "Shuffle is off" to "Aleatorio desactivado",
        "No lyrics yet" to "Aún no hay letra",
        "Fetch synced or plain lyrics online, import an LRC file, or write your own. Floral saves them in this song’s pack." to
            "Busca la letra sincronizada o en texto en línea, importa un archivo LRC o escríbela tú. Floral la guarda en el paquete de esta canción.",
        "Searching online…" to "Buscando en línea…",
        "Fetch lyrics online" to "Buscar letra en línea",
        "Import LRC" to "Importar LRC",
        "Write lyrics" to "Escribir letra",
        "SYNCED" to "SINC.",
        "PLAIN" to "TEXTO",
        " · OFFSET %s" to " · DESFASE %s",
        "%s · %s · SEARCHING…" to "%s · %s · BUSCANDO…",
        "Lyrics options" to "Opciones de letra",
        "Fetch lyrics online again" to "Buscar letra en línea otra vez",
        "Import LRC file" to "Importar archivo LRC",
        "Edit lyrics" to "Editar letra",
        "Lyrics offset…" to "Desfase de letra…",
        "Remove saved lyrics" to "Quitar letra guardada",
        "Jump to this line" to "Ir a esta línea",
        "Lyrics for this track" to "Letra de esta canción",
        "Paste plain lyrics or LRC lines like [00:12.40]First line." to
            "Pega la letra en texto o líneas LRC como [00:12.40]Primera línea.",
        "[00:12.40]Add your first line" to "[00:12.40]Escribe tu primera línea",
        "Save lyrics" to "Guardar letra",
        "Lyrics offset" to "Desfase de letra",
        "Lyrics are %s from the song. Use a positive value when lines show too early." to
            "La letra está %s respecto a la canción. Usa un valor positivo cuando las líneas salen muy pronto.",
        "The offset is saved only for this song and also applies on the always-on screen." to
            "El desfase se guarda solo para esta canción y también se aplica en la pantalla siempre activa.",
        "Reset" to "Restablecer",
        "Saved in the song pack and embedded into the Opus file." to
            "Se guarda en el paquete de la canción y se incrusta en el archivo Opus.",
        "Saved in the song pack beside the song." to
            "Se guarda en el paquete de la canción, junto al archivo.",
        "Remove %s from queue" to "Quitar %s de la cola",

        // ---- Badges ----
        "LYRICS" to "LETRA",
        "ART" to "ARTE",
        "NEW" to "NUEVA",

        // ---- Always-on / ambient ----
        "Wake Floral" to "Despertar Floral",
        "Swipe down to hide lyrics" to "Desliza hacia abajo para ocultar la letra",
        "Swipe up for lyrics · swipe sideways for songs · tap to wake" to
            "Desliza hacia arriba para la letra · hacia los lados para cambiar de canción · toca para despertar",
        "Tap to wake Floral, then fetch or import lyrics for this song." to
            "Toca para despertar Floral y luego busca o importa la letra de esta canción.",
        "Plain lyrics" to "Letra en texto",
        "Auto" to "Automático",
        "Follows the light around you and the time of day" to "Sigue la luz a tu alrededor y la hora del día",
        "Low" to "Bajo",
        "Very dim, best for a dark room" to "Muy tenue, ideal para un cuarto oscuro",
        "Medium" to "Medio",
        "A little brighter than Low" to "Un poco más brillante que Bajo",
        "High" to "Alto",
        "Brightest always-on screen" to "La pantalla siempre activa más brillante",
        "Opens the Floral always-on player when the screen turns off" to
            "Abre el reproductor siempre activo de Floral cuando se apaga la pantalla",
        "Floral always-on player" to "Reproductor siempre activo de Floral",
        "Tap to open the player" to "Toca para abrir el reproductor",

        // ---- Playback / view model messages ----
        "Starting…" to "Iniciando…",
        "Preparing YouTube downloader…" to "Preparando el descargador de YouTube…",
        "This file could not be played. It may be damaged or unsupported." to
            "No se pudo reproducir este archivo. Puede estar dañado o no ser compatible.",
        "The playback service could not be started." to "No se pudo iniciar el servicio de reproducción.",
        "The music library could not be read. Try again." to
            "No se pudo leer la biblioteca de música. Inténtalo de nuevo.",
        "The files could not be imported." to "No se pudieron importar los archivos.",
        "A YouTube import is already running." to "Ya hay una importación de YouTube en curso.",
        "Added 1 song from YouTube" to "Se añadió 1 canción de YouTube",
        "Added %d songs from YouTube" to "Se añadieron %d canciones de YouTube",
        "%s. Some items could not be downloaded." to "%s. No se pudieron descargar algunos elementos.",
        "YouTube import finished. No new songs were added." to
            "Terminó la importación de YouTube. No se añadieron canciones nuevas.",
        "Downloading…" to "Descargando…",
        "Already in your library" to "Ya está en tu biblioteca",
        "Converting to Opus…" to "Convirtiendo a Opus…",
        "The YouTube downloader stopped with code %d." to
            "El descargador de YouTube se detuvo con el código %d.",
        "Updating YouTube support…" to "Actualizando el soporte de YouTube…",
        "Preparing download…" to "Preparando la descarga…",
        "YouTube import failed." to "Falló la importación de YouTube.",
        "Listening history cleared" to "Historial de escucha borrado",
        "The song info could not be saved." to "No se pudieron guardar los datos de la canción.",
        "Saved song info for “%s”" to "Se guardaron los datos de “%s”",
        "Playlist “%s” created" to "Se creó la playlist “%s”",
        "“%s” added to new playlist “%s”" to "Se añadió “%s” a la nueva playlist “%s”",
        "Playlist renamed to “%s”" to "Playlist renombrada a “%s”",
        "Playlist “%s” deleted" to "Se eliminó la playlist “%s”",
        "“%s” is already in “%s”" to "“%s” ya está en “%s”",
        "“%s” added to “%s”" to "“%s” se añadió a “%s”",
        "Removed from “%s”" to "Se quitó de “%s”",
        "“%s” plays next" to "“%s” se reproducirá después",
        "“%s” moved to play next" to "“%s” se movió para reproducirse después",
        "“%s” is already playing" to "“%s” ya se está reproduciendo",
        "“%s” is already queued" to "“%s” ya está en la cola",
        "“%s” added to queue" to "“%s” se añadió a la cola",
        "“%s” is already in your queue" to "“%s” ya está en tu cola",
        "The player is not ready yet" to "El reproductor aún no está listo",
        "Lyrics could not be saved." to "No se pudo guardar la letra.",
        "Lyrics saved with “%s”" to "Letra guardada con “%s”",
        "Lyrics removed from the song pack" to "Letra quitada del paquete de la canción",
        "The LRC file could not be read." to "No se pudo leer el archivo LRC.",
        "That file has no usable lyrics." to "Ese archivo no tiene letra utilizable.",
        "LRC lyrics saved with “%s”" to "Letra LRC guardada con “%s”",
        "Synced lyrics fetched and saved with “%s”" to "Letra sincronizada encontrada y guardada con “%s”",
        "Lyrics fetched and saved with “%s”" to "Letra encontrada y guardada con “%s”",
        "Recognized as “%s” by %s · %s" to "Reconocida como “%s” de %s · %s",
        "The fetched lyrics could not be saved." to "No se pudo guardar la letra encontrada.",
        "No lyrics found online for “%s”." to "No se encontró letra en línea para “%s”.",
        "Detected: “%s” by %s" to "Detectada: “%s” de %s",
        "No match found. “%s” was left unchanged." to "Sin coincidencias. “%s” quedó sin cambios.",
        "No songs to detect." to "No hay canciones para detectar.",
        "Detected song info for %d of %d songs." to "Se detectaron datos para %d de %d canciones.",
        "No new song info found." to "No se encontraron datos nuevos.",
        "The artwork could not be loaded." to "No se pudo cargar la portada.",
        "The artwork could not be saved." to "No se pudo guardar la portada.",
        "Artwork saved with “%s”" to "Portada guardada con “%s”",
        "Custom artwork removed" to "Portada personalizada quitada",
        "Sleep timer ended. Playback paused." to "Terminó el temporizador. Reproducción en pausa.",
        "Could not reach the lyrics service. Check your internet connection and try again." to
            "No se pudo conectar con el servicio de letras. Revisa tu conexión a internet e inténtalo de nuevo.",

        // ---- Import summary / durations ----
        "Imported 1 song" to "Se importó 1 canción",
        "Imported %d songs" to "Se importaron %d canciones",
        "1 lyric file attached" to "1 archivo de letra adjuntado",
        "%d lyric files attached" to "%d archivos de letra adjuntados",
        "1 duplicate skipped" to "1 duplicado omitido",
        "%d duplicates skipped" to "%d duplicados omitidos",
        "1 unsupported file ignored" to "1 archivo no compatible ignorado",
        "%d unsupported files ignored" to "%d archivos no compatibles ignorados",
        "1 file could not be imported" to "No se pudo importar 1 archivo",
        "%d files could not be imported" to "No se pudieron importar %d archivos",
        "Nothing to import" to "Nada que importar",
        "under a minute" to "menos de un minuto",
        "%d hr %d min" to "%d h %d min",
        "%d hr" to "%d h",
        "%d min" to "%d min",

        // ---- Updates ----
        "unknown size" to "tamaño desconocido",
        "Could not check for updates" to "No se pudieron buscar actualizaciones",
        "Could not reach GitHub." to "No se pudo conectar con GitHub.",
        "Floral is up to date (%s)." to "Floral está al día (%s).",
        "Version %s is available." to "La versión %s está disponible.",
        "Floral updates" to "Actualizaciones de Floral",
        "Tells you when a new Floral version is ready to install" to
            "Te avisa cuando hay una nueva versión de Floral lista para instalar",
        "Small update: %s" to "Actualización pequeña: %s",
        "Full update: %s" to "Actualización completa: %s",
        "Floral %s is available" to "Floral %s está disponible",
        "%s · Tap to open Settings and update" to "%s · Toca para abrir Ajustes y actualizar",
        "Downloading small update %s · %d%%" to "Descargando actualización pequeña %s · %d%%",
        "Downloading small update %s" to "Descargando actualización pequeña %s",
        "Applying small update %s" to "Aplicando actualización pequeña %s",
        "Installing update %s" to "Instalando actualización %s",
        "Downloading full update %s · %d%%" to "Descargando actualización completa %s · %d%%",
        "Downloading full update %s" to "Descargando actualización completa %s",
    )
}
