// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.backup

import io.github.tux4us.miriquidilauncher.home.HomeCardsStore
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.tux4us.miriquidilauncher.calculator.CalculatorStore
import io.github.tux4us.miriquidilauncher.calendar.AgendaStore
import io.github.tux4us.miriquidilauncher.camera.CameraSettingsStore
import io.github.tux4us.miriquidilauncher.data.AppGroupsStore
import io.github.tux4us.miriquidilauncher.dogs.DogStore
import io.github.tux4us.miriquidilauncher.later.LaterCodec
import io.github.tux4us.miriquidilauncher.later.LaterStore
import io.github.tux4us.miriquidilauncher.music.MusicStore
import io.github.tux4us.miriquidilauncher.data.CameraStore
import io.github.tux4us.miriquidilauncher.data.FavoriteContactsStore
import io.github.tux4us.miriquidilauncher.data.FavoritesStore
import io.github.tux4us.miriquidilauncher.feed.FeedStore
import io.github.tux4us.miriquidilauncher.feed.LocalFeeds
import io.github.tux4us.miriquidilauncher.gallery.GalleryStore
import io.github.tux4us.miriquidilauncher.markets.MarketStore
import io.github.tux4us.miriquidilauncher.notes.NotesRepository
import io.github.tux4us.miriquidilauncher.notes.NotesStore
import io.github.tux4us.miriquidilauncher.podcasts.PodcastData
import io.github.tux4us.miriquidilauncher.podcasts.PodcastStore
import io.github.tux4us.miriquidilauncher.scopes.ScopeVisibility
import io.github.tux4us.miriquidilauncher.scopes.ScopeVisibilityStore
import io.github.tux4us.miriquidilauncher.ui.DefaultHiddenScopeNames
import io.github.tux4us.miriquidilauncher.ui.NetworkScopeNames
import io.github.tux4us.miriquidilauncher.ui.PinnedScopeNames
import io.github.tux4us.miriquidilauncher.ui.ScopeNames
import io.github.tux4us.miriquidilauncher.weather.WeatherServer
import io.github.tux4us.miriquidilauncher.weather.WeatherStore
import io.github.tux4us.miriquidilauncher.webapps.WebAppIcons
import io.github.tux4us.miriquidilauncher.webapps.WebAppLogic
import io.github.tux4us.miriquidilauncher.webapps.WebAppStore
import java.security.GeneralSecurityException
import kotlinx.coroutines.flow.first

/** Ergebnis eines Imports: Anzahl der übernommenen Einträge je Bereich. */
data class ImportSummary(
    val apps: Int,
    val contacts: Int?,
    val places: Int,
    val notes: Int? = null,
    /** Anzahl der Podcast-Abos bzw. der Werte im Kurse-Bestand; `null` = nicht im Backup. */
    val podcasts: Int? = null,
    val markets: Int? = null,
    val musicStations: Int? = null,
    val musicPlaylists: Int? = null,
)

/**
 * Export und Import der Launcher-Einstellungen.
 *
 * Export: Ab Android 10 über MediaStore nach `Download/MiriquidiLauncher/` (keine Berechtigung nötig), bis Android 9
 * direkt in den öffentlichen Download-Ordner (benötigt `WRITE_EXTERNAL_STORAGE`).
 * Import: über die Dateiauswahl des Systems. Dateien aus einer früheren Installation sind für MediaStore nicht
 * mehr lesbar, die Dateiauswahl funktioniert dagegen immer.
 */
class BackupManager(context: Context) {
    private val appContext = context.applicationContext
    private val appStore = FavoritesStore(appContext)
    private val contactStore = FavoriteContactsStore(appContext)
    private val weatherStore = WeatherStore(appContext)
    private val groupsStore = AppGroupsStore(appContext)
    private val notesStore = NotesStore(appContext)
    private val notes = NotesRepository(appContext, notesStore)
    private val podcastStore = PodcastStore(appContext)
    private val marketStore = MarketStore(appContext)
    private val scopeStore = ScopeVisibilityStore(appContext)
    private val feedStore = FeedStore(appContext)
    private val galleryStore = GalleryStore(appContext)
    private val calculatorStore = CalculatorStore(appContext)
    private val cameraSettingsStore = CameraSettingsStore(appContext)
    private val cameraAppStore = CameraStore(appContext)
    private val agendaStore = AgendaStore(appContext)
    private val homeCardsStore = HomeCardsStore(appContext)
    private val dogStore = DogStore(appContext)
    private val musicStore = MusicStore(appContext)
    private val webAppStore = WebAppStore(appContext)
    private val webAppIcons = WebAppIcons(appContext)
    private val laterStore = LaterStore(appContext)

    /** Aktueller Bestand als Backup-JSON. */
    private suspend fun snapshot(includeContacts: Boolean, includeFileOnlyData: Boolean): String {
        val data = BackupData(
            appFavorites = appStore.current(),
            contactFavorites = if (includeContacts) contactStore.current() else null,
            weatherFavorites = weatherStore.currentFavorites(),
            selectedPlace = weatherStore.currentSelected(),
            shadowHeights = weatherStore.currentShadowHeights(),
            appGroups = groupsStore.current(),
            // Ohne Zugriff auf Dateien (oder für QR-Codes) bleiben die Notizen außen vor.
            notes = if (includeFileOnlyData) notes.exportForBackup() else null,
            // Podcast- und Kursdaten sind zu groß bzw. zu persönlich für QR-Codes und stehen nur in der Datei.
            podcasts = if (includeFileOnlyData) podcastStore.load() else null,
            markets = if (includeFileOnlyData) marketsForBackup() else null,
            // Anordnung der Scopes ist klein und steht auch in QR-Codes; alles Weitere nur in der Datei.
            scopes = BackupScopes(scopeStore.loadHidden(ScopeNames.toSet(), DefaultHiddenScopeNames, NetworkScopeNames), scopeStore.loadOrder(ScopeNames)),
            weatherServer = if (includeFileOnlyData) weatherStore.loadServer().let { BackupWeatherServer(it?.forecastBase, it?.airBase) } else null,
            weatherDisplay = if (includeFileOnlyData) BackupWeatherDisplay(weatherStore.currentUnits(), weatherStore.currentCards()) else null,
            feed = if (includeFileOnlyData) feedForBackup() else null,
            gallery = if (includeFileOnlyData) galleryStore.load().let { BackupGallery(it.favorites, it.hiddenBuckets, it.ascending, it.showHidden) } else null,
            calculator = if (includeFileOnlyData) calculatorStore.load() else null,
            camera = if (includeFileOnlyData) cameraForBackup() else null,
            notesSettings = if (includeFileOnlyData) notesStore.settings().let { BackupNotesSettings(it.sort, it.ascending) } else null,
            agendaEnabled = if (includeFileOnlyData) agendaStore.enabled.first() else null,
            homeCards = if (includeFileOnlyData) homeCardsStore.load() else null,
            dogs = if (includeFileOnlyData) dogStore.load() else null,
            music = if (includeFileOnlyData) musicStore.load() else null,
            // Verknüpfungen aus dem Browser sind an Gerät, Benutzerprofil und Standard-Launcher gebunden und stehen nicht im Backup.
            webApps = if (includeFileOnlyData) webAppStore.current().filter { it.pin == null } else null,
            later = if (includeFileOnlyData) LaterCodec.forBackup(laterStore.current()) else null,
        )
        return BackupCodec.encode(data, Instant.now().toString())
    }

    /** Lokale Abos mit Gelesen-Markierungen; Artikel nur von importierten Feeds ohne Adresse, alle anderen werden neu abgerufen. */
    private suspend fun feedForBackup(): BackupFeed {
        val settings = feedStore.settings.first()
        val local = feedStore.loadLocal()?.let { snapshot ->
            val staticIds = snapshot.feeds.filter { it.link?.startsWith(LocalFeeds.STATIC_PREFIX) == true }.map { it.id }.toSet()
            snapshot.copy(items = snapshot.items.filter { it.feedId in staticIds }, fetchedAtMillis = 0L)
        }
        return BackupFeed(local, settings.unreadOnly, settings.loadImages, settings.fullText, settings.markScroll)
    }

    /** Ohne gerätespezifische Angaben: keine Kamerakennung, keine zuletzt aufgenommene Datei. */
    private suspend fun cameraForBackup() = BackupCamera(
        settings = cameraSettingsStore.load().copy(cameraId = null, lastUri = null, lastIsVideo = false),
        buttonApp = cameraAppStore.preferred.first(),
    )

    private suspend fun marketsForBackup() = BackupMarkets(
        positions = marketStore.positions.first(),
        choice = marketStore.chartChoice.first(),
        range = marketStore.range.first(),
        chartCurrency = marketStore.chartCurrency.first(),
        fxFrom = marketStore.fxPair.first().first,
        fxTo = marketStore.fxPair.first().second,
        yahooEnabled = marketStore.yahooEnabled.first(),
        stooqEnabled = marketStore.stooqEnabled.first(),
        baseUrl = marketStore.customBaseUrl.first(),
        holdingsVisible = marketStore.holdingsVisible.first(),
    )

    suspend fun export(includeContacts: Boolean): String = withContext(Dispatchers.IO) {
        val text = snapshot(includeContacts, includeFileOnlyData = true)
        val name = "miriquidilauncher-backup-" + LocalDateTime.now().format(FILE_TIME) + ".json"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) writeViaMediaStore(name, text) else writeLegacy(name, text)
        "$FOLDER_NAME/$name"
    }

    /**
     * Texte der QR-Codes für den aktuellen Bestand ([BackupQr]). [password] `null` = unverschlüsselt.
     * @throws BackupQr.TooLargeException wenn mehr als [BackupQr.MAX_PARTS] Codes nötig wären.
     */
    suspend fun createQrParts(includeContacts: Boolean, password: CharArray?): List<String> =
        withContext(Dispatchers.IO) { BackupQr.createParts(snapshot(includeContacts, includeFileOnlyData = false), password) }

    /** Liest die Datei hinter [uri] und ersetzt die vorhandenen Favoriten durch ihren Inhalt. */
    suspend fun import(uri: Uri): ImportSummary = withContext(Dispatchers.IO) {
        val text = appContext.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > BackupCodec.MAX_FILE_BYTES) throw BackupCodec.BackupException("Datei zu groß")
            }
            out.toString(Charsets.UTF_8.name())
        } ?: throw IOException("Datei nicht lesbar")
        restore(text, BackupCodec.MAX_FILE_BYTES)
    }

    /** Spielt ein Backup aus dem JSON-Text [text] ein (z. B. aus QR-Codes). */
    suspend fun importText(text: String): ImportSummary = withContext(Dispatchers.IO) { restore(text, BackupCodec.MAX_BYTES) }

    private suspend fun restore(text: String, maxBytes: Int): ImportSummary {
        val data = BackupCodec.decode(text, maxBytes)
        appStore.replaceAll(data.appFavorites)
        data.contactFavorites?.let { contactStore.replaceAll(it) }
        weatherStore.replaceAll(data.weatherFavorites, data.selectedPlace)
        data.shadowHeights?.let { weatherStore.saveShadowHeights(it) }
        data.appGroups?.let { groupsStore.replaceAll(it) }
        // Notizen werden nur ergänzt, nie überschrieben; ohne Zugriff auf Dateien bleiben sie unberücksichtigt.
        val restoredNotes = data.notes?.let { list ->
            try {
                notes.importFromBackup(list)
            } catch (e: IOException) {
                null
            }
        }
        data.podcasts?.let { restorePodcasts(it) }
        data.markets?.let { restoreMarkets(it) }
        restoreScopeData(data)
        return ImportSummary(
            data.appFavorites.size, data.contactFavorites?.size, data.weatherFavorites.size, restoredNotes,
            podcasts = data.podcasts?.subscriptions?.size,
            markets = data.markets?.positions?.size,
            musicStations = data.music?.stations?.size,
            musicPlaylists = data.music?.playlists?.size,
        )
    }

    /**
     * Ersetzt Abos, Favoriten, Positionen, Gehört-Markierungen, Verzeichnis und Geschwindigkeit. Heruntergeladene Folgen
     * und deren Zuordnung bleiben bestehen; der Folgen-Zwischenspeicher bleibt nur für noch abonnierte Feeds.
     */
    private suspend fun restorePodcasts(restored: PodcastData) {
        val current = podcastStore.load()
        val feeds = restored.subscriptions.map { it.feedUrl }.toSet()
        podcastStore.save(
            current.copy(
                subscriptions = restored.subscriptions,
                favorites = restored.favorites,
                positionsMs = restored.positionsMs,
                played = restored.played,
                provider = restored.provider,
                speed = restored.speed,
                episodes = current.episodes.filterKeys { it in feeds },
            ),
            withEpisodes = true,
        )
    }

    /** Ersetzt die Daten der übrigen Scopes, soweit sie im Backup stehen. Zugangsdaten und Schlüssel bleiben unberührt. */
    private suspend fun restoreScopeData(data: BackupData) {
        data.scopes?.let { s ->
            // Zustimmungen gehören zum Gerät und kommen nie aus dem Backup; Netzwerk-Scopes ohne Zustimmung bleiben ausgeblendet.
            scopeStore.loadConsented(NetworkScopeNames, ScopeNames.toSet())
            val hidden = s.hidden.filter { it in ScopeNames && it !in PinnedScopeNames }.toSet()
            scopeStore.replaceAll(hidden, ScopeVisibility.orderOf(s.order, ScopeNames))
        }
        data.weatherServer?.let { restoreWeatherServer(it) }
        data.weatherDisplay?.let { w ->
            weatherStore.saveUnits(w.units)
            weatherStore.saveCards(w.cards)
        }
        data.feed?.let { f ->
            feedStore.setUnreadOnly(f.unreadOnly)
            feedStore.setLoadImages(f.loadImages)
            feedStore.setFullText(f.fullText)
            feedStore.setMarkScroll(f.markScroll)
            if (f.local != null) feedStore.saveLocal(f.local) else feedStore.deleteLocal()
        }
        data.gallery?.let { g ->
            galleryStore.saveFavorites(g.favorites)
            galleryStore.saveHidden(g.hiddenBuckets)
            galleryStore.saveAscending(g.ascending)
            galleryStore.saveShowHidden(g.showHidden)
        }
        data.calculator?.let { calculatorStore.save(it) }
        data.camera?.let { c ->
            // Kamerakennung und zuletzt aufgenommene Datei gehören zum Gerät und bleiben erhalten.
            val current = cameraSettingsStore.load()
            cameraSettingsStore.save(c.settings.copy(cameraId = current.cameraId, lastUri = current.lastUri, lastIsVideo = current.lastIsVideo))
            cameraAppStore.setPreferred(c.buttonApp)
        }
        data.notesSettings?.let { notesStore.saveSort(it.sort, it.ascending) }
        data.agendaEnabled?.let { agendaStore.setEnabled(it) }
        data.homeCards?.let { homeCardsStore.save(it) }
        data.dogs?.let { dogStore.save(it) }
        // Bilder und PDF-Dateien stehen nicht im Backup und bleiben auf dem Gerät erhalten.
        data.later?.let { imported -> laterStore.update { LaterCodec.restore(it, imported) } }
        data.webApps?.let { imported ->
            // Symbole liegen nur auf dem Gerät: Einträge mit gleicher Kennung behalten ihr Symbol, übrige Symbole entfallen.
            // Verknüpfungen aus dem Browser gehören zum Gerät und bleiben erhalten.
            val withIcons = webAppIcons.existing()
            val keptPins = webAppStore.current().filter { it.pin != null }
            val restored = imported.map { it.copy(hasIcon = it.id in withIcons) } + keptPins
            webAppStore.replaceAll(restored)
            webAppIcons.retain(WebAppLogic.sanitize(restored).map { it.id }.toSet())
        }
        data.music?.let { restored ->
            // Zustimmung zur Sendersuche und http-Schalter gehören zum Gerät und kommen nie aus dem Backup.
            val current = musicStore.load()
            musicStore.save(restored.copy(radioEnabled = current.radioEnabled, allowHttp = current.allowHttp))
        }
    }

    /** Der Schlüssel bleibt nur erhalten, wenn die Adresse dieselbe ist; sonst muss er neu eingegeben werden. */
    private suspend fun restoreWeatherServer(restored: BackupWeatherServer) {
        val forecast = restored.forecastBase
        try {
            if (forecast == null) {
                weatherStore.saveServer(null)
            } else {
                val key = weatherStore.loadServer()?.takeIf { it.forecastBase == forecast }?.apiKey
                weatherStore.saveServer(WeatherServer(forecast, restored.airBase, key))
            }
        } catch (e: GeneralSecurityException) {
            // Keystore nicht verfügbar: Die Server-Einstellung bleibt, wie sie ist.
        }
    }

    private suspend fun restoreMarkets(m: BackupMarkets) {
        marketStore.setPositions(m.positions)
        marketStore.setChartChoice(m.choice)
        marketStore.setRange(m.range)
        marketStore.setChartCurrency(m.chartCurrency)
        marketStore.setFxPair(m.fxFrom, m.fxTo)
        marketStore.setYahooEnabled(m.yahooEnabled)
        marketStore.setStooqEnabled(m.stooqEnabled)
        marketStore.setCustomBaseUrl(m.baseUrl)
        marketStore.setHoldingsVisible(m.holdingsVisible)
    }

    private fun writeViaMediaStore(name: String, text: String) {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER_NAME")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("MediaStore")
        try {
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: throw IOException("Stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun writeLegacy(name: String, text: String) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER_NAME)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Ordner nicht anlegbar")
        File(dir, name).writeText(text, Charsets.UTF_8)
    }

    companion object {
        const val FOLDER_NAME = "MiriquidiLauncher"
        private val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** Start-Ordner der Dateiauswahl beim Import: Download/MiriquidiLauncher. */
        val IMPORT_INITIAL_URI: Uri = Uri.parse(
            "content://com.android.externalstorage.documents/document/primary%3ADownload%2F$FOLDER_NAME",
        )
    }
}
