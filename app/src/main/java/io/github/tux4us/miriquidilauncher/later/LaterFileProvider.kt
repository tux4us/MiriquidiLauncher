// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import androidx.core.content.FileProvider

/**
 * Gibt einzelne Dateien der Scope „Später“ zum Ansehen an eine andere App weiter. Nicht exportiert; Zugriff
 * besteht nur auf die Adresse, die beim Öffnen ausdrücklich freigegeben wird. Freigegebener Ordner: `files/later`.
 */
class LaterFileProvider : FileProvider()
