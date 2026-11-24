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

import java.io.File
import java.io.FileReader
import java.io.FileWriter
import java.nio.charset.StandardCharsets
import java.util.SortedSet
import java.util.TreeSet

object FormatFitProfileJson {
    @JvmStatic
    fun main(args: Array<String>) {
        val pathToJson = if (args.isNotEmpty()) args[0] else FitCodeGen.DEFAULT_INPUT_PATH

        val jsonFile = File(pathToJson).absoluteFile

        val messages: SortedSet<FitCodeGen.FitMessage> = TreeSet()
        val enumerations: SortedSet<FitCodeGen.FitEnum> = TreeSet()
        val devices: SortedSet<FitCodeGen.FitDevice> = TreeSet()

        println("Reading " + jsonFile.absolutePath)
        FileReader(jsonFile, StandardCharsets.UTF_8).use { reader ->
            FitCodeGen.readJson(reader, messages, enumerations, devices)
        }

        edit(messages, enumerations, devices)

        println("Writing " + jsonFile.absolutePath)
        FileWriter(jsonFile, StandardCharsets.UTF_8).use { writer ->
            FitCodeGen.writeJSon(writer, messages, enumerations, devices)
        }

        println("Done")
    }

    private fun edit(
        messages: SortedSet<FitCodeGen.FitMessage>,
        enumerations: SortedSet<FitCodeGen.FitEnum>,
        devices: SortedSet<FitCodeGen.FitDevice>
    ) {
        // optionally: add modification logic here
    }
}
