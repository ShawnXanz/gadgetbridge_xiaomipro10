/*  Copyright (C) 2026 Thomas Kuehne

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

package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen

import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitDevice
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitEnum
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitMessage
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.parser.FitProfileSerializer
import java.nio.charset.StandardCharsets
import java.util.SortedSet
import java.util.TreeSet
import kotlin.io.path.Path
import kotlin.io.path.bufferedReader
import kotlin.io.path.bufferedWriter

object FormatFitProfileJson {
    @JvmStatic
    fun main(args: Array<String>) {
        val pathToJson = if (args.isNotEmpty()) args[0] else FitCodeGen.DEFAULT_INPUT_PATH

        val jsonPath = Path(pathToJson).toAbsolutePath()

        val messages: SortedSet<FitMessage> = TreeSet()
        val enumerations: SortedSet<FitEnum> = TreeSet()
        val devices: SortedSet<FitDevice> = TreeSet()

        println("Reading $jsonPath")
        jsonPath.bufferedReader(StandardCharsets.UTF_8).use { reader ->
            FitProfileSerializer.readJson(reader, messages, enumerations, devices)
        }

        edit(messages, enumerations, devices)

        println("Writing $jsonPath")
        jsonPath.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            FitProfileSerializer.writeProfile(writer, messages, enumerations, devices)
        }

        println("Done")
    }

    private fun edit(
        messages: SortedSet<FitMessage>,
        enumerations: SortedSet<FitEnum>,
        devices: SortedSet<FitDevice>
    ) {
        // optionally: add modification logic here
    }
}
