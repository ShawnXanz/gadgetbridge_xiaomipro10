/*  Copyright (C) 2024-2026 José Rebelo, Daniele Gobbetti, Sebastian Dröge,
        punchdeerflyscorpion, Thomas Kuehne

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model

import kotlinx.serialization.Serializable
import java.util.SortedSet
import java.util.TreeSet

@Serializable
data class FitMessage(
    var num: Int = -1,
    var name: String? = null,
    @Serializable(with = SortedSetSerializer::class)
    var fields: SortedSet<FitField> = TreeSet()
) : Comparable<FitMessage> {
    override fun compareTo(other: FitMessage): Int = num.compareTo(other.num)
}
