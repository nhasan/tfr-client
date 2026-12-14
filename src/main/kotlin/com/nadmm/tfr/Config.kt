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

import java.nio.file.Path
import java.time.Duration

/**
 * Settings, from environment variables so the same image runs anywhere:
 *
 * - `TFR_OUTPUT_DIR`: where tfr_list.xml is written, for the web server to
 *   serve; /app/data by default
 * - `TFR_POLL_MINUTES`: how often to load the TFRs, 5 by default and at
 *   least 1
 * - `TFR_FAA_URL`: the FAA's TFR site, https://tfr.faa.gov by default
 * - `DB_URL`, `DB_USER`, `DB_PASSWORD`: the Postgres for the `tfrs` table;
 *   without `DB_PASSWORD`, only the file is written
 * - `TFR_LOG_LEVEL`, `TFR_LOG_DIR`, `TFR_LOG_KEEP_DAYS`: as nms-client's
 */
data class Config(
    val outputDir: Path,
    val pollInterval: Duration,
    val faaUrl: String,
    val dbUrl: String,
    val dbUser: String,
    val dbPassword: String?,
    /** TRACE, DEBUG, INFO, WARN or ERROR */
    val logLevel: String = "INFO",
    /** Where to write log files as well as to the console, or null for the console only */
    val logDir: Path? = null,
    val logKeepDays: Int = DEFAULT_LOG_KEEP_DAYS,
) {
    override fun toString() =
        "Config(outputDir=$outputDir, pollInterval=$pollInterval, faaUrl=$faaUrl, " +
            "dbUrl=${if (dbPassword == null) "none" else dbUrl}, dbUser=$dbUser, " +
            "logLevel=$logLevel, logDir=$logDir, logKeepDays=$logKeepDays)"

    companion object {
        const val DEFAULT_LOG_KEEP_DAYS = 14
        private val LOG_LEVELS = listOf("TRACE", "DEBUG", "INFO", "WARN", "ERROR")

        fun fromEnvironment(env: Map<String, String> = System.getenv()): Config = Config(
            outputDir = Path.of(env["TFR_OUTPUT_DIR"]?.trim()?.ifEmpty { null } ?: "/app/data"),
            pollInterval = Duration.ofMinutes((env["TFR_POLL_MINUTES"]?.trim()?.toLongOrNull() ?: 5).coerceAtLeast(1)),
            faaUrl = env["TFR_FAA_URL"]?.trim()?.trimEnd('/')?.ifEmpty { null } ?: FaaClient.DEFAULT_URL,
            dbUrl = env["DB_URL"] ?: "jdbc:postgresql://postgres:5432/postgres",
            dbUser = env["DB_USER"] ?: "postgres",
            dbPassword = env["DB_PASSWORD"]?.takeIf { it.isNotBlank() },
            logLevel = (env["TFR_LOG_LEVEL"]?.trim()?.uppercase()?.ifEmpty { null } ?: "INFO").also {
                check(it in LOG_LEVELS) { "Set TFR_LOG_LEVEL to one of ${LOG_LEVELS.joinToString()}, not $it" }
            },
            logDir = env["TFR_LOG_DIR"]?.trim()?.ifEmpty { null }?.let { Path.of(it) },
            logKeepDays = (env["TFR_LOG_KEEP_DAYS"]?.trim()?.toIntOrNull() ?: DEFAULT_LOG_KEEP_DAYS).coerceAtLeast(1),
        )
    }
}
