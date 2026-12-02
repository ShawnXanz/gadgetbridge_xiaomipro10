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
package nodomain.freeyourgadget.gadgetbridge.service.devices.garmin.fit.codegen.util

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists

object FileUtils {
    var fileWrittenCounter: Int = 0

    fun prepareTargetFolder(targetDir: File) {
        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        require(targetDir.mkdirs() || targetDir.isDirectory) {
            "Failed to create directory: ${targetDir.absolutePath}"
        }
    }

    fun writeFile(outputFile: File, content: String) {
        writeFile(outputFile.toPath(), content)
    }

    fun writeFile(outputFile: Path, content: String) {
        outputFile.parent?.createDirectories()
        Files.writeString(
            outputFile,
            content.replace(Regex("""\R"""), "\n"),
            StandardCharsets.UTF_8,
        )

        if (java.lang.Boolean.getBoolean("verbose")) {
            println("Written " + outputFile.toAbsolutePath().normalize())
        }
        fileWrittenCounter++
    }
}
