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
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitDevice
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.FileUtils
import java.io.File
import java.util.SortedSet

object DeviceEnumGenerator {
    fun generate(devices: SortedSet<FitDevice>, enumsTarget: File) {
        val output = buildString {
            appendLine(COPYRIGHT_HEADER.trimEnd())
            appendLine()
            appendLine("package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.enums;")
            appendLine()
            appendLine("import androidx.annotation.NonNull;")
            appendLine("import androidx.annotation.Nullable;")
            appendLine()
            appendLine("import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;")
            appendLine()
            appendLine(AUTO_GENERATED)
            appendLine()
            appendLine("public enum FitDevice {")
            for (device in devices) {
                val typeArg = device.type ?: "null"
                appendLine("    M${device.manufacturer}_P${device.product}(${device.manufacturer}, ${device.product}, \"${device.name}\", $typeArg),")
            }
            appendLine("    ;")
            appendLine()
            appendLine("    public final int manufacturer;")
            appendLine("    public final int product;")
            appendLine("    @NonNull")
            appendLine("    public final String name;")
            appendLine("    @Nullable")
            appendLine("    public final DeviceType type;")
            appendLine()
            appendLine("    FitDevice(int m, int p, @NonNull String n, @Nullable DeviceType t) {")
            appendLine("        manufacturer = m;")
            appendLine("        product = p;")
            appendLine("        name = n;")
            appendLine("        type = t;")
            appendLine("    }")
            appendLine("}")
        }
        FileUtils.writeFile(File(enumsTarget, "FitDevice.java"), output)
    }
}
