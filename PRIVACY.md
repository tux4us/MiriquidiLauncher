# Privacy Policy – MiriquidiLauncher

Last updated: 24 December 2026 · applies to MiriquidiLauncher 0.6.8 and later · [Deutsche Fassung](DATENSCHUTZ.md) (the German version is authoritative)

## 1. Summary

- The developer operates **no server** for the launcher. There is **no user account, no advertising, no usage analytics, no crash reporting and no Google services**. The developer receives no data from the app.
- Personal data (favourites, notes, dog profiles, holdings on the markets page, podcast subscriptions, radio stations and playlists, calculator history, etc.) is stored **on the device only**.
- Some pages (weather, markets, feed reader, messenger, notes with Nextcloud, Later with Nextcloud, podcasts) fetch data **directly from your device from third parties** and only when you use the page. These pages (weather, feed reader, podcasts, markets, messenger) are **hidden** after installation and after resetting the app; the launcher makes no connection for them until you show them in the settings ("Scopes" card) and agree in the notice dialog. An imported backup cannot show them without this consent. Connections use HTTPS; the only exception are radio streams when you switch on "Allow http streams" (off by default) in the Music scope. The Music scope itself is not a network scope: local music works without any network access; the station directory search is active only after a separate consent inside the scope. The recipients see at least your IP address (section 5).
- The launcher contains a **donation link** (Buy Me a Coffee). It is opened in the browser only when you tap it; the app sends no data in doing so, and the payment takes place outside the app (section 5).
- Permissions are requested **on first use** of the respective feature and can be revoked at any time (section 6).

## 2. Controller and contact

> Jörg Ulbricht
> Hohe Lehne 14
> 01705 Freital
> E-Mail: tux4us@online.de

Data protection officer:

> Jörg Ulbricht
> Hohe Lehne 14
> 01705 Freital
> E-Mail: tux4us@online.de

## 3. Principle: who processes what?

The launcher runs entirely on your device. The developer has no access to your data and cannot attribute it to a person. Data you enter or that the app reads from your device (contacts, calendar, photos, etc.) is processed locally only, to provide the respective feature.

For network requests (section 5), **your device** sends the request directly to the named provider, which is responsible for its own processing. The developer receives neither the requests nor the responses. Access to or storage of information on the device happens only to provide the feature you explicitly requested (Section 25(2) no. 2 TDDDG, Germany).

## 4. Data stored locally

| Feature | Data | Location |
|---|---|---|
| App favourites, app groups, scope order | App identifiers, group names, settings | App-internal storage |
| Search | Input is used for the running search only and is **not stored**. Searches installed apps, settings pages and (with permission) contacts | Memory |
| Voice input | Microphone switch, chosen recognition, downloaded language models (files of the provider, no personal data); no audio recordings | App-internal storage, not in the backup |
| Contact favourites | Name and phone number of selected contacts | App-internal storage |
| Weather | Saved places (name, coordinates), shadow heights, optionally provider, zoom level and own key of the precipitation map (key encrypted, not in backups), units, card selection, weather notification settings and keys of events already reported, last fetch (cache), optionally address and key of your own weather server | App-internal storage (key encrypted) |
| Dogs | Dog profiles (name, breed, birth date, weight, chip number, owner and phone number, vet, insurance, notes), due dates, selection of fields shown on the emergency card | App-internal storage |
| Later | Texts, web addresses and notes you share or type, due times, preferred times; copies of shared images and PDF files (25 MB at most each). Done entries are removed after 30 days. The app does not fetch shared addresses. Only if you turn on the sync with Nextcloud, the entries and files are written unencrypted to the folder `MiriquidiLauncher/Later` of your Nextcloud and read from there (credentials of Notes or the feed reader). The sync then also runs in the background, about every 15 minutes, until you turn it off. When you open an entry it hands the address or file to an app of your choice | App-internal storage, images and PDF files not in the backup |
| Markets | Your own holdings (a CSV file for import is only read, not stored), chart selection, data sources, optional Stooq key | App-internal storage (key encrypted) |
| Podcasts | Subscriptions, favourites, playback position, played marks, feed cache, downloaded episodes | App-internal storage |
| Music | Saved radio stations (import and export as a .json file only on request via the system dialog), playlists and favourites (as media library ids), equalizer settings, switches for station search, http and station logos; the music files themselves are only read | App-internal storage |
| Feed reader | Nextcloud address and user name, app password (encrypted), local feeds, read marks, cached articles | App-internal storage |
| Messenger | Nextcloud address, user name and user id, app password (encrypted), conversation list and the last 100 messages per conversation as a cache (encrypted with a key in the Android Keystore); a file to be sent is kept as a copy in the app cache until it is sent or discarded | App-internal storage, not in the backup |
| Web apps | Name, https address and opening mode per web app, optionally an icon image you picked (128 × 128 pixels, copy in private app storage); for shortcuts from the browser instead name, icon, package name of the browser app, shortcut id and user profile number (the launcher does not know the address). The launcher does not fetch the addresses; when you tap one it hands the address to your browser or a Custom Tab, and the site then sees your connection (at least the IP address) as with any browser visit | App-internal storage, icons not in the backup |
| Notes | Markdown files in the app-specific documents folder (`Android/data/<package>/files/Documents/MiriquidiNotes`), favourites, sorting, optionally Nextcloud credentials (password encrypted) | App storage |
| Calculator | Angle mode, memory, last result, history (limited) | App-internal storage |
| System | Battery statistics of up to the last 7 days (recorded by the launcher), the app's own network traffic (system counters) | App-internal storage |
| Donation notice | Number of the app version for which the one-time notice after an update was last checked (not part of the backup) | Internal app storage |
| Camera | Photos and videos in the `MiriquidiLauncher` folder of the media library; settings | Shared storage (media library) |
| Gallery | Photos and videos are shown, moved, copied, renamed, deleted or shared only on your command; Android confirms trash, delete, rename and move with a system dialog each time; the media library's trash keeps deleted items for 30 days. Favourites and hidden albums are stored locally by the app | Shared storage (media library), app storage |

Android cloud backup and device-to-device transfer are **disabled** for the app (`allowBackup=false`).

### Backup and export

On request, the backup function in the settings creates a JSON file (`Downloads/MiriquidiLauncher`). It may contain favourites (optionally without phone numbers), weather places, notes, dog profiles with due dates, podcast and markets data, feed subscriptions, texts and links of the Later page (without images and PDF files), web apps (name and address, without icons and without browser shortcuts) and settings, but **not** passwords, keys or caches. The file is **not encrypted**; other apps with access to shared storage can read it. Store it securely and delete it when no longer needed. A backup QR code contains only favourites, app groups, weather places and the scope order, **never** dog, note or markets data.

### Emergency card (dogs)

The emergency card shows the details you select as text and QR code. **Anyone who sees or scans the code can read these details**, possibly including your name and phone number. Choose the details deliberately and share the code only if you want to.

### Import from the HundeWildnis app

On request, the launcher reads only the dog profiles (file `backup_data.json`) from a backup file (`.hundebackup`) of the HundeWildnis app that you select. The file is read locally only; other content (e.g. photos) is neither evaluated nor stored.

## 5. Network connections

All connections use HTTPS (plain HTTP is blocked). The only exception: radio streams over http, only with the switch "Allow http streams" in the Music scope turned on; such streams are unencrypted and can be read or altered on the network. For technical reasons, every request transmits your **IP address** and the program identifier (user agent) `MiriquidiLauncher/<version>`. No advertising, device or account identifiers are sent. Requests are made only when you open or refresh the respective page; there are no background requests except for playback or download of podcast episodes, playback of radio stations that you started, and the optional chat notifications (off by default): when switched on in the messenger's account dialog, the launcher asks your own Nextcloud for new messages about every 15 minutes. The message text then appears in system notifications (hidden on the lock screen; can be reduced to "New message").

| Feature | Recipient | Data transmitted | Trigger |
|---|---|---|---|
| Weather, dog weather | Open-Meteo (`api.open-meteo.com`, `air-quality-api.open-meteo.com`) or your own weather server | Coordinates of the chosen place (4 decimals, about 11 m); for the "Favorites" card the coordinates of all favorites in one request; for the wind arrows of the precipitation map the coordinates of 8 to 24 grid points around the chosen place in one request | Opening or refreshing the weather page; with weather notifications switched on, additionally about once an hour in the background (selected place only, no air quality, no location lookup) |
| Place search | Open-Meteo Geocoding (`geocoding-api.open-meteo.com`) | Entered place name, language | Searching for a place |
| Precipitation map (optional, off by default) | The provider you choose: OpenWeather (`tile.openweathermap.org`) or Tomorrow.io (`api.tomorrow.io`) | Your own API key and the tile numbers of the map area (zoom, x, y; they reveal the approximate location) | Only after setting it up with your own key and only while the map is visible; at most every 10 (OpenWeather) or 30 minutes (Tomorrow.io) per tile. Your contract with the provider governs its processing. The base map (Natural Earth) is part of the app and is not downloaded |
| Current location | OpenStreetMap Nominatim (`nominatim.openstreetmap.org`) | Coordinates (4 decimals) of the coarse location supplied by the system, language | Tapping "Use current location" |
| Markets | Yahoo Finance (unofficial interface, can be switched off), CoinGecko, mempool.space or your own instance, Frankfurter (ECB rates), optionally Stooq | Identifiers of displayed values (e.g. indices, commodities, symbols), period; for "Own values" the identifiers of the entered values, for which prices and price histories (total value chart) are requested; for security search the search term or WKN/ISIN (to Yahoo Finance), likewise for each row when importing a CSV file, where the file itself is read only on your request via the system dialog and stays on the device; optionally your Stooq key (to Stooq). **Your quantities are not transmitted.** | Opening or refreshing the markets page |
| Feed reader (Nextcloud) | Your own Nextcloud instance | User name and app password (login), read status (also in batches while scrolling), subscriptions; when you end a subscription, its deletion | Opening, refreshing, scrolling or ending a subscription |
| Feed reader (local feeds) | The servers of the feeds you subscribed to; with "load images" enabled also their image servers | Request of the feed address, possibly image addresses | Opening or refreshing |
| Feed reader (full text, also with Nextcloud) | The website of the article and, with "load images" enabled, its media servers | Request of the article address (no cookies, no credentials), addresses of images, video and audio; automatic only if the feed delivers a summary and "Load full text automatically" is on, otherwise when you tap "Full text" | Opening an article |
| Notes (optional) | Your own Nextcloud instance (Notes) | Credentials, note texts for synchronisation | Synchronisation |
| Later, sync (optional, off by default) | Your own Nextcloud instance (WebDAV) | Credentials, entries (texts, addresses, notes, times), images and PDF files up to 10 MB, deletion markers | Synchronisation, only after you turn it on |
| Messenger | Your own Nextcloud instance (Talk) | User name and app password (login), read markers, messages and files you send (upload to your Nextcloud files, share in the conversation); conversations and messages are fetched | Opening the page (conversation list every 30 seconds, open conversation continuously) while the page is visible; with notifications switched on, also the conversation list and new messages about every 15 minutes in the background; sending, sending a file |
| Music, radio | Only after consent to the station search: directory radio-browser.info (community servers, address resolved via `all.api.radio-browser.info`); servers of the stations you play; servers of station logos (can be switched off) | Search term or country, stream address, logo address | Station search, playing a station, showing the station list |
| Podcasts | Servers of the subscribed podcasts and their media; directory of your choice: Apple iTunes Search (`itunes.apple.com`) or fyyd (`api.fyyd.de`) | Feed and media address, addresses of covers and episode images (thumbnails in the lists and the episode view); your search term when searching | Refreshing, playing, downloading, searching, showing episode lists |
| Language model of the built-in voice input (optional) | Alpha Cephei (`alphacephei.com`) | Download of the model file for German or English; no speech, no text | Once per language, only after consent in the notice dialog |
| Links, web search | The browser you choose or its search engine; without a browser with web search, DuckDuckGo | Search term or address | Tapping a link or "Search the web" |

The recipients are controllers in their own right. What else they process and where (also outside the EU/EEA, e.g. Yahoo, Apple or CoinGecko) is governed by their privacy policies. The launcher has no influence on this; the transmission originates from your device at your initiative. For servers you enter yourself (Nextcloud, weather server, mempool instance, feeds, podcasts), the respective operator determines the processing. Open-Meteo weather data is licensed under CC BY 4.0; see `THIRD_PARTY_NOTICES.md`.

### Voice input

The microphone in the search field works in one of two ways, which you choose in the settings ("Voice input" card):

- **Speech recognition app (default):** The launcher opens the speech recognition app installed on your device and passes only the requested language and a prompt text. That app does the recording and recognition; the launcher receives only the recognised text. **Whether speech is sent to a server is decided by that app** (for example the Google app) under its own privacy policy.
- **Built-in recognition (offline):** The launcher records only while the speech dialog is open and recognises speech on your device with Vosk. The audio stays in memory and is **neither stored nor sent**. The only transmission is the one-time download of the language model (see the table above).

Recognised text is treated like a typed search and is not stored.

### Donation link

In the settings ("Support the developer" card) and once after an update, the launcher shows a notice with a link to `https://buymeacoffee.com/tux4us`. The page is opened only when you tap the donate button, in your device's browser, not in the app. The app itself makes no connection to buymeacoffee.com and transmits no data there. The operator of Buy Me a Coffee is responsible for processing on that site (including IP address and payment data). Donations are voluntary and unlock no features.

## 6. Permissions

All permissions are optional and requested on use (exceptions: `INTERNET`, `WAKE_LOCK`, `ACCESS_WIFI_STATE` and the foreground service permission for podcasts and music, which Android grants without a prompt). Without them the respective feature is limited.

| Permission | Purpose | Leaves the device? |
|---|---|---|
| `INTERNET` | Requests as in section 5 | yes, as described there |
| `READ_CONTACTS` | Contact search, contact favourites | no |
| `CALL_PHONE`, `READ_PHONE_STATE` | Call directly after confirmation; choose SIM card (neither phone number nor device identifier is read) | no |
| `READ_CALENDAR`, `WRITE_CALENDAR` | Show, create, change, delete events; agenda card on the home page | no |
| `ACCESS_COARSE_LOCATION` | Coarse location for the weather page, only when you tap | only as coordinates to Open-Meteo/Nominatim |
| `CAMERA`, `RECORD_AUDIO` | QR scanner (decoded on the device with ZXing), camera page; sound for videos; built-in voice input (only while the speech dialog is open, recognised on the device with Vosk) | no |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (up to Android 10) | Gallery | no |
| `READ_MEDIA_AUDIO` (Android 13+; before that `READ_EXTERNAL_STORAGE`) | Music scope: list and play local music via the media library | no |
| `WAKE_LOCK`, `ACCESS_WIFI_STATE` | Playing radio streams with the screen off (Media3) | no |
| `PACKAGE_USAGE_STATS` (usage access, only with your consent in the system settings) | System page: data and cache sizes of other apps. Recent apps view: times at which apps moved to the foreground or background in the last three days, only to build the "recently used" list; they are condensed in memory, not stored and not sent. Only the apps you removed from the view are stored (package name and time, local, not in the backup) | no |
| `REQUEST_DELETE_PACKAGES` | Uninstall apps on request | no |
| `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Notification and foreground service for podcast and music playback; also the optional chat notifications of the messenger (background query about every 15 minutes, only after being switched on in the account dialog) and the optional weather notifications (fetch about once an hour, only after being switched on in the weather settings and only while the weather scope is shown) | no |

The app does **not** use `QUERY_ALL_PACKAGES`; it sees only apps with a launcher activity, camera apps and speech recognition apps.

## 7. Credentials

Passwords and keys (Nextcloud app password, Stooq key, key of your own weather server) are stored encrypted with a key in the Android Keystore (AES-256-GCM), sent only to the service they were entered for, and never written to backups.

## 8. Retention

Local data remains until you delete it in the app, clear the app data in Android settings or uninstall the app. Caches (weather, markets, feeds, episodes) are replaced on each fetch. The developer stores no data and therefore has no deletion periods. Retention at third parties is governed by their policies.

## 9. Your rights

Under the GDPR, where its conditions are met, you have the right of access (Art. 15), rectification (Art. 16), erasure (Art. 17), restriction (Art. 18), data portability (Art. 20) and objection (Art. 21). As the developer receives no personal data from the app, he cannot attribute any to a person (Art. 11 GDPR). You can view, export (backup) and delete the data on your device in the app itself. Towards the providers named in section 5, you exercise your rights with them. You can revoke permissions at any time in the Android settings. Send requests to the controller to the address in section 2.

You also have the right to lodge a complaint with a supervisory authority, in particular in the Member State of your residence or of the controller's seat. Competent for the controller: [competent data protection authority].

There is no automated decision-making including profiling (Art. 22 GDPR). Providing data is not mandatory; without a permission or network request the respective features are unavailable.

## 10. Distribution and source code

- **GitHub:** Source code and releases are hosted on GitHub (https://github.com/tux4us/MiriquidiLauncher). When visiting GitHub, opening issues or downloading, GitHub processes data under its own privacy policy. Please do not post personal data in public issues.
- **Google Play, F-Droid:** When obtaining the app through a store, the store operator processes data for delivery (e.g. account, device, installation) under its own policy. The developer receives at most anonymised statistics provided by the store (e.g. installation numbers, crash statistics in the Play Console).

## 11. Changes

This policy will be updated when the app or the legal situation changes. The current version is in the repository (`PRIVACY.md`, `DATENSCHUTZ.md`); the history is available in the Git log.
