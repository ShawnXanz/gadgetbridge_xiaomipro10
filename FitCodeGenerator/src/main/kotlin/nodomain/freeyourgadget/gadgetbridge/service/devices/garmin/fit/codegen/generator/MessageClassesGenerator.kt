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
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FieldClass
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitField
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitMessage
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.FileUtils
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.StringUtils.capitalizeRoot
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util.StringUtils.toCamelCase
import java.io.File
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.TreeSet

object MessageClassesGenerator {
    fun generate(nativeFITMessage: FitMessage, messagesDir: File, manualMessageDir: File) {
        var className = "Fit" + toCamelCase(nativeFITMessage.name!!).capitalizeRoot()
        if (File(manualMessageDir, "$className.java").exists() ||
            File(manualMessageDir, "$className.kt").exists()
        ) {
            className = "Abstract$className"
        }
        val outputFile = File(messagesDir, "$className.java")

        val imports = mutableListOf(
            "androidx.annotation.Nullable",
            "nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.FitRecordDataBuilder",
            "nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.RecordData",
            "nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.RecordDefinition",
            "nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.RecordHeader"
        )

        for (primitive in nativeFITMessage.fields) {
            val fieldType = getFieldType(primitive)
            if (!fieldType.canonicalName.startsWith("java.lang")) {
                if (fieldType.isArray) {
                    imports.add(fieldType.canonicalName.replace("[]", ""))
                } else {
                    imports.add(fieldType.canonicalName)
                }
            }
        }

        val uniqueImports = TreeSet(imports)
        val nativeNumber = nativeFITMessage.num

        val output = buildString {
            appendLine(COPYRIGHT_HEADER.trimEnd())
            appendLine("package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.messages;")
            appendLine()

            val importOrder = listOf("androidx", "java.", "nodomain.freeyourgadget")
            for (prefix in importOrder) {
                var wroteAny = false
                for (i in uniqueImports) {
                    if (i.startsWith(prefix)) {
                        appendLine("import $i;")
                        wroteAny = true
                    }
                }
                if (wroteAny) {
                    appendLine()
                }
            }

            var wroteOthers = false
            for (i in uniqueImports) {
                if (importOrder.none { prefix -> i.startsWith(prefix) }) {
                    appendLine("import $i;")
                    wroteOthers = true
                }
            }
            if (wroteOthers) {
                appendLine()
            }

            appendLine(AUTO_GENERATED)
            appendLine("public class $className extends RecordData {")
            appendLine("    public $className(final RecordDefinition recordDefinition, final RecordHeader recordHeader) {")
            appendLine("        super(recordDefinition, recordHeader);")
            appendLine()
            appendLine("        final int nativeNumber = recordDefinition.getNativeFITMessage().getNumber();")
            appendLine("        if (nativeNumber != $nativeNumber) {")
            appendLine("            throw new IllegalArgumentException(\"$className expects native messages of \" + $nativeNumber + \", got \" + nativeNumber);")
            appendLine("        }")
            appendLine("    }")

            for (primitive in nativeFITMessage.fields) {
                val fieldType = getFieldType(primitive)
                val fieldTypeName = if (fieldType.isArray) {
                    fieldType.simpleName.replace("[]", "")
                } else {
                    fieldType.simpleName
                }
                val getterName = method("get", primitive)
                if (primitive.UOM != null) {
                    append("    /// UNIT_" + primitive.UOM)
                }
                appendLine()
                appendLine("    @Nullable")
                if (fieldType.isArray) {
                    appendLine("    public $fieldTypeName[] $getterName() {")
                    appendLine("        return getArrayFieldByNumber(${primitive.num}, $fieldTypeName.class);")
                } else {
                    appendLine("    public $fieldTypeName $getterName() {")
                    appendLine("        return getFieldByNumber(${primitive.num}, $fieldTypeName.class);")
                }
                appendLine("    }")
            }

            appendLine()
            appendLine("    /**")
            appendLine("     * @noinspection unused")
            appendLine("     */")
            appendLine("    public static class Builder extends FitRecordDataBuilder {")
            appendLine("        public Builder() {")
            appendLine("            super($nativeNumber);")
            appendLine("        }")

            for (primitive in nativeFITMessage.fields) {
                if ("STRING[]" == primitive.base) {
                    // setting STRING[] is not yet supported by the encoder
                    continue
                }

                val fieldType = getFieldType(primitive)
                val fieldTypeName = fieldType.simpleName
                val setterName = method("set", primitive)
                val castIfArray = if (fieldType.isArray) "(Object[]) " else ""

                if (primitive.UOM != null) {
                    append("        /// UNIT_" + primitive.UOM)
                }
                appendLine()
                appendLine("        public Builder $setterName(final $fieldTypeName value) {")
                appendLine("            setFieldByNumber(${primitive.num}, ${castIfArray}value);")
                appendLine("            return this;")
                appendLine("        }")
            }

            appendLine()
            appendLine("        @Override")
            appendLine("        public $className build() {")
            appendLine("            return ($className) super.build();")
            appendLine("        }")
            appendLine()
            appendLine("        @Override")
            appendLine("        public $className build(final int localMessageType) {")
            appendLine("            return ($className) super.build(localMessageType);")
            appendLine("        }")
            appendLine("    }")
            appendLine("}")
        }

        FileUtils.writeFile(outputFile, output)
    }

    fun getFieldType(primitive: FitField): FieldClass {
        if (primitive.arrayLen >= 0) {
            val base = primitive.copy(arrayLen = -1)
            val baseClass = getFieldType(base)
            return FieldClass(baseClass.canonicalName + "[]", true)
        }
        if (primitive.type != null) {
            return when (primitive.type) {
                "ALARM" -> FieldClass(LocalTime::class.java)
                "Bool" -> FieldClass(Boolean::class.javaObjectType)
                "DayOfWeek" -> FieldClass(DayOfWeek::class.java)
                "FILE_TYPE" ->
                    FieldClass("nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.FileType.FILETYPE")
                "TEMPERATURE" -> FieldClass(Int::class.javaObjectType)
                "DateTime" -> FieldClass(Long::class.javaObjectType)
                "LocalDateTime" -> FieldClass(Long::class.javaObjectType)
                "COORDINATE" -> FieldClass(Double::class.javaObjectType)
                else ->
                    FieldClass(
                        "nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.enums." +
                            primitive.type
                    )
            }
        }

        when (primitive.base) {
            "ENUM", "SINT8", "UINT8", "SINT16", "UINT16", "UINT8Z", "UINT16Z", "BYTE" ->
                return if (primitive.scale != 1.0) {
                    FieldClass(Float::class.javaObjectType)
                } else {
                    FieldClass(Int::class.javaObjectType)
                }
            "SINT32", "UINT32", "UINT32Z", "SINT64", "UINT64", "UINT64Z" ->
                return if (primitive.scale != 1.0) {
                    FieldClass(Double::class.javaObjectType)
                } else {
                    FieldClass(Long::class.javaObjectType)
                }
            "STRING" ->
                return FieldClass(String::class.java)
            "FLOAT32" ->
                return FieldClass(Float::class.javaObjectType)
            "FLOAT64" ->
                return FieldClass(Double::class.javaObjectType)
        }

        throw RuntimeException("Unknown base type " + primitive.base)
    }

    private fun method(methodName: String, primitive: FitField): String {
        return methodName + toCamelCase(primitive.name!!).capitalizeRoot()
    }
}
