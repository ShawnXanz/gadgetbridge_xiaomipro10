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
package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator

import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.GeneratorConstants.COPYRIGHT_HEADER
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.GeneratorConstants.DIRECT_ACCESS_MESSAGES
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.GeneratorConstants.NATIVE_HEADER
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitMessage
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.FileUtils
import java.io.File
import java.io.PrintWriter
import java.util.SortedSet
import kotlin.math.roundToLong

object NativeMessagesGenerator {
    fun generate(messages: SortedSet<FitMessage>, outputDir: File) {
        val result = generate(messages)
        FileUtils.writeFile(File(outputDir, "NativeFITMessages.java"), result)
    }

    fun generate(fitMessages: SortedSet<FitMessage>): String = buildString {
        appendLine(COPYRIGHT_HEADER.trim())
        appendLine()
        appendLine(NATIVE_HEADER)

        for (message in fitMessages) {
            val directAccess = DIRECT_ACCESS_MESSAGES.binarySearch(message.num) >= 0
            if (directAccess) {
                appendLine("    public static NativeFITMessage FIT_${message.name} = new NativeFITMessage(${message.num}, \"${message.name}\", List.of(")
            } else {
                appendLine("    public static NativeFITMessage FIT_${message.name}() { return new NativeFITMessage(${message.num}, \"${message.name}\", List.of(")
            }

            val fields = message.fields.toTypedArray()
            for (i in fields.indices) {
                val field = fields[i]
                val size = if (field.stringLen > 0) field.stringLen else 0
                val scale: Number = run {
                    val longScale = field.scale.roundToLong()
                    if (longScale.toDouble() == field.scale) {
                        longScale
                    } else {
                        field.scale
                    }
                }
                val offset: Number = run {
                    val longOffset = field.offset.roundToLong()
                    if (longOffset.toDouble() == field.offset) {
                        longOffset
                    } else {
                        field.offset
                    }
                }

                val typeArg = if (field.type == null) "null" else field.type
                val fieldDefinition = if (size > 0) {
                    "new FieldDefinitionPrimitive(${field.num}, ${field.base}, $size, \"${field.name}\", $typeArg, $scale, $offset)"
                } else if (field.offset != 0.0 || field.scale != 1.0 || field.type != null || field.UOM != null) {
                    "new FieldDefinitionPrimitive(${field.num}, ${field.base}, \"${field.name}\", $typeArg, $scale, $offset)"
                } else {
                    "new FieldDefinitionPrimitive(${field.num}, ${field.base}, \"${field.name}\")"
                }

                val isLast = i + 1 >= fields.size
                val comma = if (isLast) "" else ","
                val unitComment = field.UOM?.let { " // UNIT_$it" } ?: ""
                appendLine("            $fieldDefinition$comma$unitComment")
            }
            if (directAccess) {
                appendLine("    ));")
            } else {
                appendLine("    ));}")
            }
        }

        appendLine("    static final SortedMap<Integer, NativeFITMessage> mapKnownMessages() {")
        appendLine("        SortedMap<Integer, NativeFITMessage> map = new TreeMap<>();")
        appendLine("        NativeFITMessage mesg;")
        for (message in fitMessages) {
            val directAccess = DIRECT_ACCESS_MESSAGES.binarySearch(message.num) >= 0
            if (directAccess) {
                appendLine("        map.put(${message.num}, FIT_${message.name});")
            } else {
                appendLine("        map.put(${message.num}, FIT_${message.name}());")
            }
        }
        appendLine("        return map;")
        appendLine("    }")
        appendLine("}")
    }

    fun generate(fitMessages: SortedSet<FitMessage>, printer: PrintWriter) {
        printer.print(generate(fitMessages))
    }
}
