/*
 * FlightIntel for Pilots
 *
 * Copyright 2026 Nadeem Hasan <nhasan@nadmm.com>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.nadmm.tfr

import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * One run: reads the FAA's TFRs into the TFR list, writes it, as
 * tfr_list.xml, for the app's versions that read it, and hands the TFRs to
 * [store], when there is one, for FlightIntel-api to serve.
 */
class Loader(
    private val faa: FaaClient,
    private val outputDir: Path,
    private val store: TfrStore? = null,
) {
    private val log = LoggerFactory.getLogger(Loader::class.java)

    data class Result(val loaded: Int, val failed: Int, val written: Boolean)

    fun run(now: Instant = Instant.now()): Result {
        val listed = faa.list()
        val root = XmlElement("TFRList")
        val parser = TfrParser(root)
        val seen = HashSet<String>()
        var loaded = 0
        var failed = 0
        for (tfr in listed) {
            if (!seen.add(tfr.notamId)) continue
            try {
                parser.parse(faa.detail(tfr.notamId), tfr.type)
                log.debug("Fetched {}", faa.detailUrl(tfr.notamId))
                loaded++
            } catch (e: Exception) {
                log.warn("Failed {}: {}", faa.detailUrl(tfr.notamId), e.toString())
                failed++
            }
        }
        root.attr("count", loaded)
        root.attr("timestamp", now.truncatedTo(ChronoUnit.SECONDS).toString())

        // None loaded is more likely the FAA's trouble than no TFRs: keep what's there
        val written = loaded > 0
        if (written) {
            write(outputDir.resolve(LIST_FILE), XmlWriter.write(root))
            write(outputDir.resolve(CONTROL_FILE), "Loaded $loaded TFRs")
            store?.replaceAll(TfrJson.fromList(root, parser.schedules), now)
        }
        return Result(loaded, failed, written)
    }

    /** Writes [content] to a temporary file first, so the file is never seen half written */
    private fun write(file: Path, content: String) {
        Files.createDirectories(file.parent)
        val tmp = file.resolveSibling("${file.fileName}.tmp")
        Files.writeString(tmp, content)
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        const val LIST_FILE = "tfr_list.xml"
        const val CONTROL_FILE = "tfr_control.txt"
    }
}
