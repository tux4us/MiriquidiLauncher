// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.tux4us.miriquidilauncher.R

/**
 * Eine Scope ist eine Seite neben der Startseite, die per Wischen oder über den Scopes-Button erreichbar ist.
 * Die Reihenfolge hier ist die Standardreihenfolge im Scopes-Menü und im seitlichen Pager (rechts neben der Startseite);
 * in den Einstellungen lässt sie sich ändern (siehe `ScopeVisibility.orderOf`).
 * Scopes mit [network] rufen Daten im Internet ab; sie sind nach der Installation ausgeblendet und werden erst nach Zustimmung
 * des Nutzers eingeblendet (siehe `ScopeVisibilityStore`). Scopes mit [canHide] lassen sich in den Einstellungen ausblenden; die Einstellungen selbst bleiben immer sichtbar.
 * Eine neue Scope braucht einen Eintrag hier und einen Zweig im seitlichen Pager von `LauncherScreen`.
 */
enum class Scope(@StringRes val label: Int, @DrawableRes val icon: Int, val canHide: Boolean = true, val network: Boolean = false) {
    AppFavorites(R.string.scope_app_favorites, R.drawable.ic_star),
    ContactFavorites(R.string.scope_contact_favorites, R.drawable.ic_person),
    AppGroups(R.string.scope_app_groups, R.drawable.ic_folder),
    Weather(R.string.scope_weather, R.drawable.ic_weather, network = true),
    Dogs(R.string.scope_dogs, R.drawable.ic_dog),
    Calendar(R.string.scope_calendar, R.drawable.ic_calendar),
    Later(R.string.scope_later, R.drawable.ic_later),
    Feed(R.string.scope_feed, R.drawable.ic_feed, network = true),
    Podcasts(R.string.scope_podcasts, R.drawable.ic_podcasts, network = true),
    Music(R.string.scope_music, R.drawable.ic_music),
    Markets(R.string.scope_markets, R.drawable.ic_markets, network = true),
    Calculator(R.string.scope_calculator, R.drawable.ic_calculator),
    Converter(R.string.scope_converter, R.drawable.ic_converter),
    System(R.string.scope_system, R.drawable.ic_system),
    Gallery(R.string.scope_gallery, R.drawable.ic_gallery),
    Notes(R.string.scope_notes, R.drawable.ic_notes),
    Chat(R.string.scope_chat, R.drawable.ic_message, network = true),
    WebApps(R.string.scope_webapps, R.drawable.ic_web),
    Settings(R.string.scope_settings, R.drawable.ic_settings, canHide = false),
    Camera(R.string.scope_camera, R.drawable.ic_camera),
}

/** Namen aller Scopes in Standardreihenfolge und die der nicht ausblendbaren. */
internal val ScopeNames: List<String> = Scope.entries.map { it.name }
internal val PinnedScopeNames: Set<String> = Scope.entries.filter { !it.canHide }.map { it.name }.toSet()

/** Scopes, die Daten im Internet abrufen. Sie erscheinen erst nach ausdrücklicher Zustimmung in den Einstellungen. */
internal val NetworkScopeNames: Set<String> = Scope.entries.filter { it.network }.map { it.name }.toSet()

/** Nach Installation oder Zurücksetzen ausgeblendet: alle Netzwerk-Scopes und die Scope „Hunde“. */
internal val DefaultHiddenScopeNames: Set<String> = NetworkScopeNames + Scope.Dogs.name
