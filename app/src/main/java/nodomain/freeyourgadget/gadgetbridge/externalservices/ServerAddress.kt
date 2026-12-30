/*  Copyright (C) 2026 Dany Mestas

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.externalservices

import androidx.core.net.toUri

/**
 * The address of a self-hosted server as the user [typed] it, made complete: https when no scheme
 * is given, and no trailing slash, query or fragment. Null when it is not a web address.
 */
internal fun serverAddressOf(typed: String): String? {
    val address = typed.trim()
    // "http:/myserver" would otherwise be read as the host "http".
    if (Regex("https?:(?!//).*", RegexOption.IGNORE_CASE).matches(address)) return null
    // Told by "://" and not by Uri.getScheme, which takes the host of "myserver:8080" for a scheme.
    val uri = (if ("://" in address) address else "https://$address").toUri()
    val scheme = uri.scheme?.lowercase()
    if (scheme != "https" && scheme != "http") return null
    if (uri.host.isNullOrBlank() || address.any { it.isWhitespace() }) return null
    return "$scheme://${uri.encodedAuthority}${uri.encodedPath.orEmpty().trimEnd('/')}"
}

/** Whether what is sent to [server], credentials included, can be read on the way. */
internal fun isUnencrypted(server: String): Boolean = server.startsWith("http://")
