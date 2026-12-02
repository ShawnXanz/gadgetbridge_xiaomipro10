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

import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.GeneratorConstants.AUTO_GENERATED
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.generator.GeneratorConstants.COPYRIGHT_HEADER
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitMessage
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.FileUtils
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.StringUtils.capitalizeRoot
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.StringUtils.toCamelCase
import java.io.File
import java.util.SortedSet

object DataFactoryGenerator {
    fun generate(messages: SortedSet<FitMessage>, outputDir: File) {
        val result = buildString {
            appendLine(COPYRIGHT_HEADER.trimEnd())
            appendLine()
            appendLine("package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.messages;")
            appendLine()
            appendLine("import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.RecordData;")
            appendLine("import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.RecordDefinition;")
            appendLine("import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.RecordHeader;")
            appendLine()
            appendLine(AUTO_GENERATED)
            appendLine("public class FitRecordDataFactory {")
            appendLine("    private FitRecordDataFactory() {")
            appendLine("        // use create")
            appendLine("    }")
            appendLine()
            appendLine("    public static RecordData create(final RecordDefinition recordDefinition, final RecordHeader recordHeader) {")
            appendLine("        return switch (recordDefinition.getNativeFITMessage().getNumber()) {")
            for (value in messages) {
                val className = "Fit" + toCamelCase(value.name!!).capitalizeRoot()
                appendLine("            case ${value.num} -> new $className(recordDefinition, recordHeader);")
            }
            appendLine("            default -> new RecordData(recordDefinition, recordHeader);")
            appendLine("        };")
            appendLine("    }")
            appendLine("}")
        }

        FileUtils.writeFile(File(outputDir, "FitRecordDataFactory.java"), result)
    }
}
