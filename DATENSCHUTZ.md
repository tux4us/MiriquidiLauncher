# Datenschutzerklärung MiriquidiLauncher

Stand: 24. Dezember 2026 · gilt für MiriquidiLauncher ab Version 0.6.8 · [English version](PRIVACY.md)

## 1. Kurzfassung

- Der Entwickler betreibt **keinen Server** für den Launcher. Es gibt **kein Benutzerkonto, keine Werbung, keine Nutzungsanalyse, keine Absturzberichte und keine Google-Dienste**. Der Entwickler erhält keine Daten aus der App.
- Persönliche Daten (Favoriten, Notizen, Hundeprofile, Kurse-Bestand, Podcast-Abos, Radiosender und Wiedergabelisten, Rechner-Verlauf u. a.) werden **nur auf dem Gerät** gespeichert.
- Einige Seiten (Wetter, Kurse, FeedReader, Messenger, Notizen mit Nextcloud, Später mit Nextcloud, Podcasts) rufen Daten **direkt vom Gerät aus bei Drittanbietern** ab, und zwar erst, wenn du die Seite benutzt. Diese Seiten (Wetter, FeedReader, Podcasts, Kurse, Messenger) sind nach der Installation und nach dem Zurücksetzen der App **ausgeblendet**; der Launcher stellt für sie keine Verbindung her, bis du sie in den Einstellungen (Karte „Scopes“) einblendest und im Hinweisdialog zustimmst. Ein eingespieltes Backup kann sie nicht ohne diese Zustimmung einblenden. Die Verbindungen sind per HTTPS; einzige Ausnahme sind Radiostreams, wenn du in der Scope „Musik“ den Schalter „http-Streams erlauben“ (standardmäßig aus) einschaltest. Die Scope „Musik“ selbst ist keine Netzwerk-Scope: Lokale Musik funktioniert ohne Netzwerk; die Sendersuche im Verzeichnis ist erst nach einer eigenen Zustimmung in der Scope aktiv. Die Empfänger sehen dabei mindestens deine IP-Adresse (Abschnitt 5).
- Der Launcher enthält einen **Spendenlink** (Buy Me a Coffee). Er wird nur auf dein Tippen im Browser geöffnet; die App sendet dabei keine Daten, die Zahlung läuft außerhalb der App (Abschnitt 5).
- Berechtigungen werden **erst bei der ersten Nutzung** der jeweiligen Funktion angefragt und sind widerrufbar (Abschnitt 6).

## 2. Verantwortlicher und Kontakt

Verantwortlich für diese Datenschutzerklärung und das Angebot der App:

> Jörg Ulbricht
> Hohe Lehne 14
> 01705 Freital
> E-Mail: tux4us@online.de

Datenschutzbeauftragter:

> Jörg Ulbricht
> Hohe Lehne 14
> 01705 Freital
> E-Mail: tux4us@online.de

## 3. Grundsatz: Wer verarbeitet was?

Der Launcher läuft vollständig auf deinem Gerät. Der Entwickler hat auf deine Daten keinen Zugriff und kann sie nicht einer Person zuordnen. Daten, die du in die App eingibst oder die die App aus deinem Gerät liest (Kontakte, Kalender, Fotos u. a.), werden nur lokal verarbeitet, um die jeweilige Funktion bereitzustellen.

Bei Netzwerkabrufen (Abschnitt 5) sendet **dein Gerät** die Anfrage direkt an den genannten Anbieter. Dieser ist für seine Verarbeitung selbst verantwortlich. Der Entwickler erhält weder die Anfragen noch die Antworten.

Soweit die App auf Informationen im Endgerät zugreift oder dort speichert, geschieht das ausschließlich, um die von dir ausdrücklich gewünschte Funktion bereitzustellen (§ 25 Abs. 2 Nr. 2 TDDDG).

## 4. Lokal gespeicherte Daten

| Funktion | Daten | Speicherort |
|---|---|---|
| App-Favoriten, App-Gruppen, Scope-Reihenfolge | Kennungen von Apps, Namen der Gruppen, Einstellungen | Interner App-Speicher |
| Suche | Eingabe wird nur für die laufende Suche verwendet und **nicht gespeichert**. Durchsucht werden installierte Apps, Einstellungsseiten und (nur mit Berechtigung) Kontakte | Arbeitsspeicher |
| Spracheingabe | Schalter für das Mikrofon, gewählte Erkennung, geladene Sprachmodelle (Dateien des Anbieters, keine persönlichen Daten); keine Tonaufnahmen | Interner App-Speicher, nicht im Backup |
| Kontakt-Favoriten | Name und Telefonnummer ausgewählter Kontakte | Interner App-Speicher |
| Wetter | Gespeicherte Orte (Name, Koordinaten), Schattenhöhen, optional Anbieter, Zoomstufe und eigener Schlüssel der Niederschlagskarte (Schlüssel verschlüsselt, nicht im Backup), Einheiten, Kartenauswahl, Einstellungen der Wetter-Benachrichtigungen und Schlüssel bereits gemeldeter Ereignisse, letzter Abruf (Zwischenspeicher), optional Adresse und Schlüssel eines eigenen Wetterservers | Interner App-Speicher (Schlüssel verschlüsselt) |
| Hunde | Hundeprofile (Name, Rasse, Geburtsdatum, Gewicht, Chipnummer, Besitzer und Telefonnummer, Tierarzt, Versicherung, Hinweise), Fälligkeiten, Auswahl der Angaben auf der Notfallkarte | Interner App-Speicher |
| Später | Von dir geteilte oder eingegebene Texte, Webadressen und Notizen, Zeitpunkte, Uhrzeiten; Kopien geteilter Bilder und PDF-Dateien (je höchstens 25 MB). Erledigtes wird nach 30 Tagen entfernt. Die App ruft geteilte Adressen nicht ab. Nur wenn du den Abgleich mit Nextcloud einschaltest, werden die Einträge und Dateien unverschlüsselt in deinen Nextcloud-Ordner `MiriquidiLauncher/Later` geschrieben und von dort gelesen (Zugangsdaten der Notizen oder des FeedReaders). Der Abgleich läuft dann auch im Hintergrund, etwa alle 15 Minuten, bis du ihn ausschaltest. Beim Öffnen übergibt sie die Adresse oder die Datei an eine App deiner Wahl | Interner App-Speicher, Bilder und PDF nicht im Backup |
| Kurse | Eigener Bestand („Eigene Werte“; eine CSV-Datei zum Import wird nur gelesen, nicht gespeichert), Diagrammauswahl, Datenquellen, optional Stooq-Schlüssel | Interner App-Speicher (Schlüssel verschlüsselt) |
| Podcasts | Abos, Favoriten, Hörposition, Gehört-Markierungen, Zwischenspeicher der Feeds, heruntergeladene Folgen | Interner App-Speicher |
| Musik | Gespeicherte Radiosender (Import und Export als .json-Datei nur auf deinen Wunsch über den Systemdialog), Wiedergabelisten und Favoriten (als Kennungen der Mediathek), Equalizer-Einstellungen, Schalter für Sendersuche, http und Senderlogos; die Musikdateien selbst werden nur gelesen | Interner App-Speicher |
| FeedReader | Nextcloud-Adresse und Benutzername, App-Passwort (verschlüsselt), lokale Feeds, Gelesen-Markierungen, zwischengespeicherte Artikel | Interner App-Speicher |
| Messenger | Nextcloud-Adresse, Benutzername und Benutzer-Id, App-Passwort (verschlüsselt), Raumliste und je Gespräch die letzten 100 Nachrichten als Zwischenspeicher (verschlüsselt mit einem Schlüssel im Android-Keystore); eine zu sendende Datei liegt bis zum Senden oder Verwerfen als Kopie im App-Cache | Interner App-Speicher, nicht im Backup |
| Webapps | Name, https-Adresse und Öffnungsart je Webapp, optional ein selbst gewähltes Symbolbild (128 × 128 Pixel, Kopie im privaten App-Speicher); bei Verknüpfungen aus dem Browser stattdessen Name, Symbol, Paketname der Browser-App, Kennung der Verknüpfung und Nummer des Benutzerprofils (die Adresse kennt der Launcher nicht). Der Launcher ruft die Adressen nicht ab; beim Antippen übergibt er sie an deinen Browser bzw. einen Custom Tab, und die aufgerufene Seite sieht dann deine Verbindung (mindestens die IP-Adresse) wie bei jedem Aufruf im Browser | Interner App-Speicher, Symbole nicht im Backup |
| Notizen | Markdown-Dateien im app-eigenen Dokumentenordner (`Android/data/<Paket>/files/Documents/MiriquidiNotes`), Favoriten, Sortierung, optional Nextcloud-Zugang (Passwort verschlüsselt) | App-Speicher |
| Rechner | Winkelmodus, Speicherwert, letztes Ergebnis, Verlauf (begrenzt) | Interner App-Speicher |
| System | Akku-Statistik der letzten bis zu 7 Tage (vom Launcher aufgezeichnet), eigener Netzwerkverkehr der App (Zähler des Systems) | Interner App-Speicher |
| Spendenhinweis | Nummer der App-Version, bei der zuletzt auf den einmaligen Hinweis nach einem Update geprüft wurde (nicht im Backup) | Interner App-Speicher |
| Kamera | Fotos und Videos im Ordner `MiriquidiLauncher` der Mediathek; Einstellungen | Gemeinsamer Speicher (Mediathek) |
| Galerie | Fotos und Videos werden nur auf deinen Befehl angezeigt, verschoben, kopiert, umbenannt, gelöscht oder geteilt; Papierkorb, Löschen, Umbenennen und Verschieben bestätigt Android jeweils mit einem Systemdialog; der Papierkorb der Mediathek hält gelöschte Medien 30 Tage vor. Favoriten und ausgeblendete Alben speichert die App lokal | Gemeinsamer Speicher (Mediathek), App-Speicher |

Android-Cloud-Backup und Gerät-zu-Gerät-Übertragung sind für die App **ausgeschaltet** (`allowBackup=false`).

### Backup und Export

Die Backup-Funktion in den Einstellungen erzeugt auf Wunsch eine JSON-Datei (Ordner `Downloads/MiriquidiLauncher`). Sie kann Favoriten (optional ohne Telefonnummern), Wetterorte, Notizen, Hundeprofile mit Fälligkeiten, Podcast- und Kursdaten, Feed-Abos, Texte und Links der Scope „Später“ (ohne Bilder und PDF-Dateien), Webapps (Name und Adresse, ohne Symbole und ohne Browser-Verknüpfungen) und Einstellungen enthalten, **nicht** aber Passwörter, Schlüssel oder Zwischenspeicher. Die Datei ist **nicht verschlüsselt**. Andere Apps mit Zugriff auf den gemeinsamen Speicher können sie lesen. Bewahre sie sicher auf und lösche sie, wenn du sie nicht mehr brauchst. Ein Backup-QR-Code enthält nur Favoriten, App-Gruppen, Wetterorte und die Scope-Anordnung, **nie** Hunde-, Notiz- oder Kursdaten.

### Notfallkarte (Hunde)

Die Notfallkarte zeigt die von dir gewählten Angaben als Text und QR-Code. **Jede Person, die den Code sieht oder scannt, kann diese Angaben lesen**, darunter ggf. deinen Namen und deine Telefonnummer. Wähle die Angaben bewusst aus und gib den Code nur weiter, wenn du es willst.

### Import aus der HundeWildnis-App

Auf deinen Wunsch liest der Launcher aus einer von dir gewählten Sicherungsdatei der HundeWildnis-App (`.hundebackup`) ausschließlich die Hundeprofile (Datei `backup_data.json`). Die Datei wird nur lokal gelesen; sonstige Inhalte (z. B. Fotos) werden nicht ausgewertet oder gespeichert.

## 5. Netzwerkverbindungen

Alle Verbindungen laufen verschlüsselt über HTTPS (unverschlüsseltes HTTP ist gesperrt). Einzige Ausnahme: Radiostreams über http, nur mit eingeschaltetem Schalter „http-Streams erlauben“ in der Scope „Musik“; solche Streams sind nicht verschlüsselt und können im Netzwerk mitgelesen oder verändert werden. Die App sendet bei jeder Anfrage technisch bedingt deine **IP-Adresse** und den Programmkennzeichner (User-Agent) `MiriquidiLauncher/<Version>`. Es werden keine Werbe-, Geräte- oder Konto-Kennungen gesendet. Ein Abruf erfolgt nur, wenn du die jeweilige Seite öffnest oder aktualisierst; es gibt keinen Hintergrundabruf mit Ausnahme der Wiedergabe oder des Downloads von Podcast-Folgen, der Wiedergabe von Radiosendern, die du gestartet hast, und der optionalen Chat-Benachrichtigungen (standardmäßig aus): Sind sie im Konto-Dialog des Messengers eingeschaltet, fragt der Launcher etwa alle 15 Minuten bei deiner eigenen Nextcloud nach neuen Nachrichten. Der Text der Nachrichten erscheint dann in Benachrichtigungen des Systems (auf dem Sperrbildschirm verborgen; abschaltbar auf „Neue Nachricht“).

| Funktion | Empfänger | Übertragene Daten | Auslöser |
|---|---|---|---|
| Wetter, Hunde-Wetter | Open-Meteo (`api.open-meteo.com`, `air-quality-api.open-meteo.com`) oder dein eigener Wetterserver | Koordinaten des gewählten Ortes (4 Nachkommastellen, ca. 11 m); für die Karte „Favoriten“ die Koordinaten aller Favoriten in einem Abruf; für die Windpfeile der Niederschlagskarte die Koordinaten von 8 bis 24 Rasterpunkten um den gewählten Ort in einem Abruf | Öffnen oder Aktualisieren der Wetterseite; bei eingeschalteten Wetter-Benachrichtigungen zusätzlich etwa stündlich im Hintergrund (nur gewählter Ort, ohne Luftqualität, ohne Standortabfrage) |
| Ortssuche | Open-Meteo Geocoding (`geocoding-api.open-meteo.com`) | eingegebener Ortsname, Sprache | Suche nach einem Ort |
| Niederschlagskarte (optional, Standard aus) | der von dir gewählte Anbieter: OpenWeather (`tile.openweathermap.org`) oder Tomorrow.io (`api.tomorrow.io`) | dein eigener API-Schlüssel und die Kachelnummern des Kartenausschnitts (Zoomstufe, x, y; ergeben den ungefähren Ort) | nur nach Einrichtung mit eigenem Schlüssel und nur, solange die Karte sichtbar ist; höchstens alle 10 (OpenWeather) bzw. 30 Minuten (Tomorrow.io) je Kachel. Dein Vertrag mit dem Anbieter regelt dessen Verarbeitung. Die Grundkarte (Natural Earth) ist in der App enthalten und wird nicht abgerufen |
| Aktueller Standort | OpenStreetMap Nominatim (`nominatim.openstreetmap.org`) | Koordinaten (4 Nachkommastellen) des vom System gelieferten groben Standorts, Sprache | Tippen auf „Aktuellen Standort verwenden“ |
| Kurse | Yahoo Finance (inoffizielle Schnittstelle, abschaltbar), CoinGecko, mempool.space oder eigene Instanz, Frankfurter (EZB-Kurse), optional Stooq | Kennungen der angezeigten Werte (z. B. Indizes, Rohstoffe, Symbole), Zeitraum; für „Eigene Werte“ die Kennungen der eingetragenen Werte, zu denen Kurse und Kursverläufe (Diagramm des Gesamtwerts) abgerufen werden; bei der Wertpapiersuche der Suchbegriff bzw. die WKN/ISIN (an Yahoo Finance), ebenso beim Import einer CSV-Datei je Zeile die ISIN bzw. WKN, wobei die Datei selbst nur auf deinen Wunsch über den Systemdialog gelesen wird und auf dem Gerät bleibt; ggf. dein Stooq-Schlüssel (an Stooq). **Deine Stückzahlen werden nicht übertragen.** | Öffnen oder Aktualisieren der Kursseite |
| FeedReader (Nextcloud) | deine eigene Nextcloud-Instanz | Benutzername und App-Passwort (Anmeldung), Gelesen-Status (auch gebündelt beim Scrollen), Abonnements; beim Beenden eines Abonnements dessen Löschung | Öffnen, Aktualisieren, Scrollen oder Beenden eines Abonnements |
| FeedReader (lokale Feeds) | die Server der Feeds, die du abonniert hast; bei eingeschaltetem „Bilder laden“ auch deren Bildserver | Abruf der Feed-Adresse, ggf. Bild-Adressen | Öffnen oder Aktualisieren |
| FeedReader (Volltext, auch mit Nextcloud) | die Webseite des Artikels und, bei eingeschaltetem „Bilder laden“, deren Medienserver | Abruf der Artikel-Adresse (ohne Cookies und Zugangsdaten), Adressen von Bildern, Video und Audio; automatisch nur, wenn der Feed eine Kurzfassung liefert und „Volltext automatisch laden“ eingeschaltet ist, sonst beim Tippen auf „Volltext“ | Öffnen eines Artikels |
| Notizen (optional) | deine eigene Nextcloud-Instanz (Notes) | Zugangsdaten, Notiztexte zum Abgleich | Abgleich |
| Später, Abgleich (optional, standardmäßig aus) | deine eigene Nextcloud-Instanz (WebDAV) | Zugangsdaten, Einträge (Texte, Adressen, Notizen, Zeitpunkte), Bilder und PDF-Dateien bis 10 MB, Löschvermerke | Abgleich, nur nach Einschalten durch dich |
| Messenger | deine eigene Nextcloud-Instanz (Talk) | Benutzername und App-Passwort (Anmeldung), Gelesen-Markierungen, von dir gesendete Nachrichten und Dateien (Upload in deinen Nextcloud-Dateibereich, Freigabe im Gespräch); abgerufen werden Gespräche und Nachrichten | Öffnen der Seite (Raumliste alle 30 Sekunden, offenes Gespräch laufend), solange die Seite sichtbar ist; bei eingeschalteten Benachrichtigungen zusätzlich Raumliste und neue Nachrichten etwa alle 15 Minuten im Hintergrund; Senden, Datei senden |
| Musik, Radio | Nur nach Zustimmung zur Sendersuche: Verzeichnis radio-browser.info (Community-Server, Adresse wird über `all.api.radio-browser.info` ermittelt); Server der abgespielten Radiosender; Server der Senderlogos (abschaltbar) | Suchbegriff bzw. Land, Stream-Adresse, Logo-Adresse | Sendersuche, Abspielen eines Senders, Anzeigen der Senderliste |
| Podcasts | Server der abonnierten Podcasts und ihrer Medien; Verzeichnis nach deiner Wahl: Apple iTunes Search (`itunes.apple.com`) oder fyyd (`api.fyyd.de`) | Feed- und Medienadresse, Adressen der Cover und Folgenbilder (Vorschaubilder in den Listen und der Folgenansicht); bei der Suche dein Suchbegriff | Aktualisieren, Abspielen, Download, Suche, Anzeigen der Folgenlisten |
| Sprachmodell der eingebauten Spracheingabe (optional) | Alpha Cephei (`alphacephei.com`) | Abruf der Modelldatei für Deutsch bzw. Englisch; keine Sprache, kein Text | einmalig je Sprache, nur nach Zustimmung im Hinweisdialog |
| Links, Websuche | der von dir gewählte Browser bzw. die von ihm genutzte Suchmaschine; ohne Browser mit Websuche DuckDuckGo | Suchbegriff bzw. Adresse | Tippen auf einen Link bzw. „Im Web suchen“ |

Die genannten Empfänger sind eigene Verantwortliche. Welche Daten sie darüber hinaus verarbeiten und wo (auch außerhalb der EU/des EWR, etwa bei Yahoo, Apple oder CoinGecko), richtet sich nach deren Datenschutzerklärungen. Darauf hat der Launcher keinen Einfluss; die Übermittlung geht von deinem Gerät auf deine Veranlassung aus. Bei Servern, die du selbst einträgst (Nextcloud, Wetterserver, Mempool-Instanz, Feeds, Podcasts), bestimmt der jeweilige Betreiber die Verarbeitung.

Die Wetterdaten von Open-Meteo stehen unter CC BY 4.0; Näheres in `THIRD_PARTY_NOTICES.md`.

### Spracheingabe

Das Mikrofon im Suchfeld arbeitet auf einem von zwei Wegen, die du in den Einstellungen (Karte „Spracheingabe“) wählst:

- **Spracherkennungs-App (Standard):** Der Launcher öffnet die auf deinem Gerät installierte Spracherkennungs-App und übergibt ihr nur die gewünschte Sprache und einen Hinweistext. Aufnahme und Erkennung übernimmt diese App; der Launcher erhält nur den erkannten Text. **Ob dabei Sprache an einen Server gesendet wird, bestimmt die jeweilige App** (zum Beispiel die Google-App) nach deren Datenschutzerklärung.
- **Eingebaute Erkennung (offline):** Der Launcher nimmt nur auf, solange der Sprachdialog geöffnet ist, und erkennt die Sprache mit Vosk auf deinem Gerät. Die Tonspur bleibt im Arbeitsspeicher und wird **weder gespeichert noch gesendet**. Übertragen wird nur einmalig der Abruf des Sprachmodells (siehe Tabelle oben).

Der erkannte Text wird wie eine getippte Sucheingabe behandelt und nicht gespeichert.

### Spendenlink

In den Einstellungen (Karte „Entwickler unterstützen“) und einmalig nach einem Update zeigt der Launcher einen Hinweis mit einem Link zu `https://buymeacoffee.com/tux4us`. Die Seite wird erst geöffnet, wenn du die Spenden-Schaltfläche tippst, und zwar im Browser deines Geräts, nicht in der App. Die App stellt selbst keine Verbindung zu buymeacoffee.com her und überträgt keine Daten dorthin. Für die Verarbeitung auf der Seite (u. a. IP-Adresse, Zahlungsdaten) ist der Betreiber von Buy Me a Coffee verantwortlich. Spenden sind freiwillig und schalten keine Funktionen frei.

## 6. Berechtigungen

Alle Berechtigungen sind optional und werden erst beim Gebrauch der Funktion angefragt (Ausnahme: `INTERNET`, `WAKE_LOCK`, `ACCESS_WIFI_STATE` und die Vordergrunddienst-Berechtigung für Podcasts und Musik, die Android ohne Abfrage erteilt). Ohne sie bleibt die jeweilige Funktion eingeschränkt.

| Berechtigung | Zweck | Verlässt das Gerät? |
|---|---|---|
| `INTERNET` | Abrufe nach Abschnitt 5 | ja, wie dort beschrieben |
| `READ_CONTACTS` | Kontaktsuche, Kontakt-Favoriten | nein |
| `CALL_PHONE`, `READ_PHONE_STATE` | Direkt anrufen nach Bestätigung; Auswahl der SIM-Karte (es wird weder Rufnummer noch Gerätekennung gelesen) | nein |
| `READ_CALENDAR`, `WRITE_CALENDAR` | Termine anzeigen, anlegen, ändern, löschen; Termin-Card der Startseite | nein |
| `ACCESS_COARSE_LOCATION` | Grober Standort für die Wetterseite, nur auf Tippen | nur als Koordinaten an Open-Meteo/Nominatim |
| `CAMERA`, `RECORD_AUDIO` | QR-Scanner (Dekodierung mit ZXing auf dem Gerät), Kamera-Seite; Ton bei Videos; eingebaute Spracheingabe (nur bei geöffnetem Sprachdialog, Erkennung mit Vosk auf dem Gerät) | nein |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (bis Android 10) | Galerie | nein |
| `READ_MEDIA_AUDIO` (ab Android 13; davor `READ_EXTERNAL_STORAGE`) | Musik-Scope: lokale Musik über die Mediathek auflisten und abspielen | nein |
| `WAKE_LOCK`, `ACCESS_WIFI_STATE` | Wiedergabe von Radiostreams bei ausgeschaltetem Bildschirm (Media3) | nein |
| `PACKAGE_USAGE_STATS` (Nutzungszugriff, nur auf deine Zustimmung in den Systemeinstellungen) | Systemseite: Daten- und Cachegrößen anderer Apps. App-Übersicht: Zeitpunkte, zu denen Apps der letzten drei Tage in den Vordergrund oder Hintergrund wechselten, nur um die Liste „zuletzt verwendet“ zu bilden; sie werden im Arbeitsspeicher verdichtet, nicht gespeichert und nicht gesendet. Gespeichert wird nur, welche Apps du aus der Übersicht entfernt hast (Paketname und Zeitpunkt, lokal, nicht im Backup) | nein |
| `REQUEST_DELETE_PACKAGES` | Apps auf Wunsch deinstallieren | nein |
| `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Benachrichtigung und Vordergrunddienst der Podcast- und Musikwiedergabe; außerdem die optionalen Chat-Benachrichtigungen des Messengers (Abfrage etwa alle 15 Minuten im Hintergrund, nur nach dem Einschalten im Konto-Dialog) und die optionalen Wetter-Benachrichtigungen (Abruf etwa stündlich, nur nach dem Einschalten in den Wetter-Einstellungen und nur bei eingeblendeter Wetter-Scope) | nein |

Die App verwendet **kein** `QUERY_ALL_PACKAGES`; sie sieht nur Apps mit Launcher-Aktivität, Kamera-Apps und Spracherkennungs-Apps.

## 7. Zugangsdaten

Passwörter und Schlüssel (Nextcloud-App-Passwort, Stooq-Schlüssel, Schlüssel eines eigenen Wetterservers) werden mit einem Schlüssel im Android-Keystore (AES-256-GCM) verschlüsselt gespeichert, nur an den jeweils eingetragenen Dienst gesendet und nicht in Backups geschrieben.

## 8. Speicherdauer

Lokale Daten bleiben, bis du sie in der App löschst, die App-Daten in den Android-Einstellungen löschst oder die App deinstallierst. Zwischenspeicher (Wetter, Kurse, Feeds, Folgen) werden bei jedem Abruf ersetzt. Der Entwickler speichert keine Daten und hat deshalb keine Löschfristen. Die Speicherdauer bei Dritten richtet sich nach deren Erklärungen.

## 9. Deine Rechte

Du hast nach der DSGVO, soweit deren Voraussetzungen vorliegen, das Recht auf Auskunft (Art. 15), Berichtigung (Art. 16), Löschung (Art. 17), Einschränkung der Verarbeitung (Art. 18), Datenübertragbarkeit (Art. 20) und Widerspruch (Art. 21). Da der Entwickler keine personenbezogenen Daten aus der App erhält, kann er sie auch keiner Person zuordnen (Art. 11 DSGVO). Die Daten auf deinem Gerät kannst du in der App selbst einsehen, exportieren (Backup) und löschen. Gegenüber den in Abschnitt 5 genannten Anbietern machst du deine Rechte dort geltend. Einwilligungen (Berechtigungen) kannst du jederzeit in den Android-Einstellungen widerrufen. Anfragen an den Verantwortlichen richtest du an die Adresse in Abschnitt 2.

Du hast außerdem das Recht, dich bei einer Datenschutzaufsichtsbehörde zu beschweren, insbesondere in dem Mitgliedstaat deines Aufenthaltsorts oder des Sitzes des Verantwortlichen. Zuständig ist für den Verantwortlichen: [zuständige Landesdatenschutzbehörde].

Eine automatisierte Entscheidungsfindung einschließlich Profiling (Art. 22 DSGVO) findet nicht statt. Die Bereitstellung von Daten ist nicht vorgeschrieben; ohne Berechtigung oder Netzabruf stehen die betreffenden Funktionen nicht zur Verfügung.

## 10. Bezug und Quellcode

- **GitHub:** Quellcode und Veröffentlichungen liegen auf GitHub (https://github.com/tux4us/MiriquidiLauncher). Beim Besuch von GitHub, bei Issues und beim Herunterladen verarbeitet GitHub Daten nach seiner eigenen Datenschutzerklärung. Bitte schreibe in öffentliche Issues keine persönlichen Daten.
- **Google Play, F-Droid:** Beim Bezug über einen App-Store verarbeitet der Betreiber des Stores Daten zur Auslieferung (z. B. Konto, Gerät, Installation) nach seiner eigenen Erklärung. Der Entwickler erhält daraus allenfalls anonymisierte Statistiken (z. B. Installationszahlen, Absturzstatistiken der Play Console), die der Store bereitstellt.

## 11. Änderungen

Diese Erklärung wird angepasst, wenn sich die App oder die Rechtslage ändert. Die jeweils gültige Fassung steht im Repository (`DATENSCHUTZ.md`); der Verlauf ist in der Git-Historie nachvollziehbar.
