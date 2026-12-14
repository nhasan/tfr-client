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
import kotlin.system.exitProcess

/**
 * Keeps tfr_list.xml, and the `tfrs` table when there's a database, up to
 * date from the FAA's TFR site, in place of load_tfr.pl. Runs until stopped,
 * loading every poll interval; with `--once` it loads once and exits,
 * failing if no TFR could be loaded.
 */
fun main(args: Array<String>) {
    val log = LoggerFactory.getLogger("tfr-client")
    val config = try {
        Config.fromEnvironment()
    } catch (e: IllegalStateException) {
        log.error(e.message)
        exitProcess(2)
    }
    Logging.configure(config.logLevel, config.logDir, config.logKeepDays)
    log.info("Starting with {}", config)

    val store = config.dbPassword?.let { TfrStore(config.dbUrl, config.dbUser, it) }
    store?.ensureSchema()
    val loader = Loader(FaaClient(config.faaUrl), config.outputDir, store)

    fun load(): Loader.Result {
        val started = System.nanoTime()
        val result = loader.run()
        val seconds = (System.nanoTime() - started) / 1e9
        log.info("Loaded {} TFRs, {} failed{}; took {} s", result.loaded, result.failed,
            if (result.written) "" else ", nothing written", String.format("%.1f", seconds))
        return result
    }

    if ("--once" in args) {
        if (load().loaded == 0) exitProcess(1)
        return
    }

    while (true) {
        try {
            load()
        } catch (e: Exception) {
            // The next run tries again; what was written last stays
            log.error("Load failed: {}", e.toString(), e)
        }
        Thread.sleep(config.pollInterval.toMillis())
    }
}
