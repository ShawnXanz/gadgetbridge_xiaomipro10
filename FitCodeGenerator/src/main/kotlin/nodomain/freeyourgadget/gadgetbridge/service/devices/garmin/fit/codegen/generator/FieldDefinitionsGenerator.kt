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

import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitEnum
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.FileUtils
import java.io.File

object FieldDefinitionsGenerator {
    fun generate(
        enumerations: Iterable<FitEnum>,
        fieldTarget: File
    ) {
        val output = buildString {
            append(GeneratorConstants.fieldDefinitionsHeader())
            for (fitEnum in enumerations) {
                appendLine("    ${fitEnum.name},")
            }
            appendLine("    ;")
            appendLine("    public static FieldDefinition create(int localNumber, int size, FieldDefinitions field, BaseType baseType, String name, double scale, int offset) {")
            appendLine("        return switch (field) {")
            for (fitEnum in enumerations) {
                append(GeneratorConstants.enumCreation(fitEnum.name!!))
            }
            appendLine("            default -> throw new UnsupportedOperationException(field.toString());")
            appendLine("        };")
            appendLine("    }")
            appendLine("}")
        }

        FileUtils.writeFile(File(fieldTarget, "FieldDefinitions.java"), output)
    }
}
