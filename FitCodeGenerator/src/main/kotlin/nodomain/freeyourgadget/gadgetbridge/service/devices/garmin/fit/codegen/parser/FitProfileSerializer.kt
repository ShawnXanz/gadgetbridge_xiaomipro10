package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.parser

import kotlinx.serialization.json.Json
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitDevice
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitEnum
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitEnumEntry
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitField
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitMessage
import nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.model.FitProfile
import java.io.Reader
import java.io.Writer
import java.util.SortedSet
import java.util.TreeSet
import kotlin.math.roundToLong

object FitProfileSerializer {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = false
        explicitNulls = false
    }

    fun readProfile(reader: Reader): FitProfile {
        val jsonText = reader.readText()
        val profile = json.decodeFromString<FitProfile>(jsonText)

        for (message in profile.messages) {
            for (field in message.fields) {
                normalizeField(field)
            }
        }

        return profile
    }

    fun readJson(
        reader: Reader,
        messages: MutableCollection<FitMessage>,
        enumerations: MutableCollection<FitEnum>,
        devices: SortedSet<FitDevice>
    ) {
        val profile = readProfile(reader)
        messages.addAll(profile.messages)
        enumerations.addAll(profile.enumerations)
        devices.addAll(profile.devices)
    }

    fun normalizeField(field: FitField) {
        if (field.arrayLen < 0) {
            field.arrayLen = -1
        }
        if (field.stringLen <= 0) {
            field.stringLen = -1
        }
        if (field.base != null && field.type != null && field.base == field.type) {
            field.type = null
        }
        if (field.base == "STRING") {
            if (field.scale != 1.0) {
                throw IllegalArgumentException("unexpected scale value for STRING field " + field.name + " (#" + field.num + ")")
            }
            if (field.offset != 0.0) {
                throw IllegalArgumentException("unexpected offset value for STRING field " + field.name + " (#" + field.num + ")")
            }
        }
    }

    fun writeProfile(
        writer: Writer,
        messages: SortedSet<FitMessage>?,
        enums: SortedSet<FitEnum>?,
        devices: SortedSet<FitDevice>?
    ) {
        writer.write(formatProfileJson(messages, enums, devices))
        writer.flush()
    }

    fun formatProfileJson(
        messages: SortedSet<FitMessage>?,
        enums: SortedSet<FitEnum>?,
        devices: SortedSet<FitDevice>?
    ): String = buildString {
        append("{\n")
        append("  \"description\": \"Gadgetbridge community maintained description of the Flexible and Interoperable Data Transfer (FIT) file format, used to enable interoperability with Garmin and iGPSPORT manufactured gadgets.\",\n")

        if (messages != null && messages.isNotEmpty()) {
            append("  \"messages\": [\n")
            val msgList = messages.toList()
            for (mIdx in msgList.indices) {
                val m = msgList[mIdx]
                append("    {\n")
                append("      \"num\": ").append(m.num).append(",\n")
                append("      \"name\": \"").append(escapeJsonString(m.name)).append("\",\n")
                if (m.fields.isEmpty()) {
                    append("      \"fields\": []\n")
                } else {
                    append("      \"fields\": [\n")
                    val fieldList = m.fields.toList()
                    for (fIdx in fieldList.indices) {
                        val f = fieldList[fIdx]
                        append("        ").append(formatFieldJson(f))
                        if (fIdx + 1 < fieldList.size) append(",")
                        append("\n")
                    }
                    append("      ]\n")
                }
                append("    }")
                if (mIdx + 1 < msgList.size) append(",")
                append("\n")
            }
            append("  ],\n")
        } else {
            append("  \"messages\": [],\n")
        }

        if (enums != null && enums.isNotEmpty()) {
            append("  \"enumerations\": [\n")
            val enumList = enums.toList()
            for (eIdx in enumList.indices) {
                val fitEnum = enumList[eIdx]
                append("    {\n")
                append("      \"name\": \"").append(escapeJsonString(fitEnum.name)).append("\",\n")
                if (fitEnum.topUp > -1) {
                    append("      \"topUp\": ").append(fitEnum.topUp).append(",\n")
                }
                val validEntries = fitEnum.entries.filter { entry ->
                    entry.name != null && entry.name != "${fitEnum.name}_${entry.num}"
                }
                if (validEntries.isEmpty()) {
                    append("      \"entries\": []\n")
                } else {
                    append("      \"entries\": [\n")
                    for (entryIdx in validEntries.indices) {
                        val entry = validEntries[entryIdx]
                        append("        ").append(formatEnumEntryJson(entry))
                        if (entryIdx + 1 < validEntries.size) append(",")
                        append("\n")
                    }
                    append("      ]\n")
                }
                append("    }")
                if (eIdx + 1 < enumList.size) append(",")
                append("\n")
            }
            append("  ],\n")
        } else {
            append("  \"enumerations\": [],\n")
        }

        if (devices != null && devices.isNotEmpty()) {
            append("  \"devices\": [\n")
            val devList = devices.toList()
            for (dIdx in devList.indices) {
                val dev = devList[dIdx]
                append("    ").append(formatDeviceJson(dev))
                if (dIdx + 1 < devList.size) append(",")
                append("\n")
            }
            append("  ]\n")
        } else {
            append("  \"devices\": []\n")
        }
        append("}\n")
    }

    private fun formatNumeric(value: Double): String {
        val l = value.roundToLong()
        return if (l.toDouble() == value) l.toString() else value.toString()
    }

    private fun escapeJsonString(str: String?): String? {
        if (str == null) return null
        // Json.encodeToString returns the quoted string (e.g. "hello"), so we strip the surrounding quotes
        return json.encodeToString(str).removeSurrounding("\"")
    }

    fun formatFieldJson(f: FitField): String = buildString {
        append("{\"num\":").append(f.num)
        append(",\"name\":\"").append(escapeJsonString(f.name)).append("\"")
        append(",\"base\":\"").append(escapeJsonString(f.base)).append("\"")
        if (f.scale != 1.0) {
            append(",\"scale\":").append(formatNumeric(f.scale))
        }
        if (f.type != null) {
            append(",\"type\":\"").append(escapeJsonString(f.type)).append("\"")
        }
        if (f.offset != 0.0) {
            append(",\"offset\":").append(formatNumeric(f.offset))
        }
        if (f.arrayLen >= 0) {
            append(",\"arrayLen\":").append(f.arrayLen)
        }
        if (f.stringLen >= 0) {
            append(",\"stringLen\":").append(f.stringLen)
        }
        if (f.UOM != null) {
            append(",\"UOM\":\"").append(escapeJsonString(f.UOM)).append("\"")
        }
        append("}")
    }

    fun formatEnumEntryJson(entry: FitEnumEntry): String = buildString {
        val name = entry.name
        val label = entry.label
        val text = entry.text
        append("{\"num\":").append(entry.num)
        append(",\"name\":\"").append(escapeJsonString(name)).append("\"")
        if (label != null) {
            append(",\"label\":\"").append(escapeJsonString(label)).append("\"")
        }
        if (text != null) {
            append(",\"text\":\"").append(escapeJsonString(text)).append("\"")
        }
        append("}")
    }

    fun formatDeviceJson(dev: FitDevice): String = buildString {
        val name = dev.name
        val type = dev.type
        append("{\"manufacturer\":").append(dev.manufacturer)
        append(",\"product\":").append(dev.product)
        append(",\"name\":\"").append(escapeJsonString(name)).append("\"")
        if (!type.isNullOrEmpty()) {
            append(",\"type\":\"").append(escapeJsonString(type)).append("\"")
        }
        append("}")
    }
}
