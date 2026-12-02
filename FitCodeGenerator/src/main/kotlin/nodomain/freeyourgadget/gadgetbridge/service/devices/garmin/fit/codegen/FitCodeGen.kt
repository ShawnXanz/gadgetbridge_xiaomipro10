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
package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen

import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.DataFactoryGenerator
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.DeviceEnumGenerator
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.EnumClassesGenerator
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.FieldDefinitionsGenerator
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.MessageClassesGenerator
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.NativeMessagesGenerator
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitDevice
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitEnum
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitMessage
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.parser.FitProfileSerializer
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.FileUtils
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.SortedSet
import java.util.TreeSet
import kotlin.io.path.Path
import kotlin.io.path.bufferedReader
import kotlin.io.path.exists
import kotlin.system.exitProcess

object FitCodeGen {
    const val DEFAULT_INPUT_PATH = "FitCodeGenerator/src/main/resources/fit_profile.json"

    @JvmStatic
    fun main(args: Array<String>) {
        val startTime = System.currentTimeMillis()

        val pathToJson = if (args.isNotEmpty()) args[0] else DEFAULT_INPUT_PATH
        val pathToOutput = if (args.size > 1) args[1] else "app/build/generated/sources/fit/nodomain/freeyourgadget/gadgetbridge/service/devices/garmin/fit/"
        val pathToManual = if (args.size > 2) args[2] else "app/src/main/java/nodomain/freeyourgadget/gadgetbridge/service/devices/garmin/fit/"

        val jsonPath = Path(pathToJson).toAbsolutePath()
        if (!jsonPath.exists()) {
            System.err.println("Input file not found: $jsonPath")
            exitProcess(1)
        }
        val outputDir = File(pathToOutput).absoluteFile

        val messages: SortedSet<FitMessage> = TreeSet()
        val enumerations: SortedSet<FitEnum> = TreeSet()
        val devices: SortedSet<FitDevice> = TreeSet()
        jsonPath.bufferedReader(StandardCharsets.UTF_8).use { reader ->
            FitProfileSerializer.readJson(reader, messages, enumerations, devices)
        }

        val messagesTarget = File(outputDir, "messages").absoluteFile
        val messagesManual = File(pathToManual, "messages").absoluteFile

        val enumsTarget = File(outputDir, "enums").absoluteFile

        val fieldTarget = File(outputDir, "fieldDefinitions").absoluteFile
        val fieldManual = File(pathToManual, "fieldDefinitions").absoluteFile

        FileUtils.prepareTargetFolder(messagesTarget)
        FileUtils.prepareTargetFolder(enumsTarget)
        FileUtils.prepareTargetFolder(fieldTarget)

        NativeMessagesGenerator.generate(messages, outputDir)
        DataFactoryGenerator.generate(messages, messagesTarget)
        for (message in messages) {
            MessageClassesGenerator.generate(message, messagesTarget, messagesManual)
        }
        for (enumeration in enumerations) {
            EnumClassesGenerator.generateEnumFile(enumeration, enumsTarget)
            EnumClassesGenerator.generateEnumFieldDefinitionFile(enumeration, fieldTarget, fieldManual)
        }
        FieldDefinitionsGenerator.generate(enumerations, fieldTarget)
        DeviceEnumGenerator.generate(devices, enumsTarget)

        val time = System.currentTimeMillis() - startTime
        println("Written ${FileUtils.fileWrittenCounter} files to $outputDir in ${time}ms")
    }
}
