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
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitEnum
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.FileUtils
import java.io.File

object EnumClassesGenerator {
    fun generateEnumFile(enumeration: FitEnum, enumsTarget: File) {
        if (enumeration.entries.isEmpty()) {
            return
        }
        val enumFile = File(enumsTarget, enumeration.name + ".java")
        val canary = enumeration.entries.first()

        val lines = when {
            null != canary.label -> labelEnumLines(enumeration)
            null != canary.text -> textEnumLines(enumeration)
            else -> plainEnumLines(enumeration)
        }
        val output = buildString {
            appendLine(COPYRIGHT_HEADER.trimEnd())
            appendLine()
            appendLine("package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.enums;")
            appendLine()
            for (imp in lines.imports) {
                appendLine(imp)
            }
            appendLine(AUTO_GENERATED)
            appendLine("public enum ${enumeration.name} {")
            for (entry in lines.entries) {
                appendLine(entry)
            }
            appendLine("    ;")
            appendLine()
            for (member in lines.members) {
                appendLine(member)
            }
            appendLine("}")
        }

        FileUtils.writeFile(enumFile, output)
    }

    private class EnumBody(val imports: List<String>, val entries: List<String>, val members: List<String>)

    private fun labelEnumLines(enumeration: FitEnum): EnumBody {
        return EnumBody(
            imports = listOf(
                "import androidx.annotation.StringRes;",
                "",
                "import nodomain.freeyourgadget.gadgetbridge.R;",
                ""
            ),
            entries = enumeration.entries.map { "    ${it.name}(${it.num}, ${it.label})," },
            members = listOf(
                "    public final int num;",
                "",
                "    @StringRes",
                "    public final int label;",
                "",
                "    ${enumeration.name}(final int n, @StringRes final int l) {",
                "        num = n;",
                "        label = l;",
                "    }",
                "",
                "    @Override",
                "    public String toString() {",
                "        return EnumHelper.getString(label, this);",
                "    }"
            )
        )
    }

    private fun textEnumLines(enumeration: FitEnum): EnumBody {
        return EnumBody(
            imports = listOf(
                "import androidx.annotation.NonNull;",
                ""
            ),
            entries = enumeration.entries.map { "    ${it.name}(${it.num}, \"${it.text}\")," },
            members = listOf(
                "    public final int num;",
                "    @NonNull",
                "    public final String text;",
                "",
                "    ${enumeration.name}(final int n, @NonNull final String t) {",
                "        num = n;",
                "        text = t;",
                "    }",
                "",
                "    @Override",
                "    public String toString() {",
                "        return text;",
                "    }"
            )
        )
    }

    private fun plainEnumLines(enumeration: FitEnum): EnumBody {
        return EnumBody(
            imports = emptyList(),
            entries = plainEntries(enumeration),
            members = listOf(
                "    public final int num;",
                "",
                "    ${enumeration.name}(final int n) {",
                "        num = n;",
                "    }"
            )
        )
    }

    private fun plainEntries(enumeration: FitEnum): List<String> {
        val entries = mutableListOf<String>()
        if (enumeration.topUp >= 0) {
            var next = 0
            for (entry in enumeration.entries) {
                while (next < entry.num) {
                    entries.add("    ${enumeration.name}_${next}(${next}),")
                    next++
                }
                entries.add("    ${entry.name}(${entry.num}),")
                next = entry.num + 1
            }
            while (next <= enumeration.topUp) {
                entries.add("    ${enumeration.name}_${next}(${next}),")
                next++
            }
        } else {
            for (entry in enumeration.entries) {
                entries.add("    ${entry.name}(${entry.num}),")
            }
        }
        return entries
    }

    fun generateEnumFieldDefinitionFile(
        enumeration: FitEnum,
        fieldTarget: File,
        fieldManual: File
    ) {
        val manualFile = File(fieldManual, "FieldDefinition" + enumeration.name + ".java")
        if (manualFile.exists() || File(fieldManual, "FieldDefinition" + enumeration.name + ".kt").exists()) {
            return
        }

        val output = GeneratorConstants.fieldDefinitionSource(enumeration.name!!)

        FileUtils.writeFile(File(fieldTarget, "FieldDefinition" + enumeration.name + ".java"), output)
    }
}
