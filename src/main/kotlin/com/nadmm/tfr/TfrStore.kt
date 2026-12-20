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
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant

/**
 * The TFRs in Postgres, for FlightIntel-api: the `tfrs` table, a row a TFR
 * with its search fields and all of it as JSON, and `tfr_sync_state`, when
 * they were last loaded and how many there were.
 */
class TfrStore(private val connect: () -> Connection) {
    private val log = LoggerFactory.getLogger(TfrStore::class.java)

    constructor(url: String, user: String, password: String) :
        this({ DriverManager.getConnection(url, user, password) })

    /** Creates the tables when missing */
    fun ensureSchema() = connect().use { conn ->
        conn.createStatement().use { st ->
            st.execute(
                "CREATE TABLE IF NOT EXISTS tfrs (" +
                    "notam_id text PRIMARY KEY, type text, name text, city text, state text, facility text, " +
                    "active timestamptz, expires timestamptz, data jsonb NOT NULL, loaded timestamptz NOT NULL)"
            )
            // Where it was in the FAA's list, for the API to keep that order
            st.execute("ALTER TABLE tfrs ADD COLUMN IF NOT EXISTS seq integer")
            st.execute("ALTER TABLE tfrs ADD COLUMN IF NOT EXISTS schedules jsonb")
            st.execute(
                "CREATE TABLE IF NOT EXISTS tfr_sync_state (" +
                    "id smallint PRIMARY KEY DEFAULT 1 CHECK (id = 1), last_load timestamptz, count integer)"
            )
        }
    }

    /**
     * Replaces the TFRs with [tfrs], loaded at [now], in one transaction, so
     * the API never sees some old and some new. Those gone from the FAA's list,
     * cancelled or expired, go with them.
     */
    fun replaceAll(tfrs: List<Tfr>, now: Instant) = connect().use { conn ->
        conn.autoCommit = false
        try {
            conn.createStatement().use { it.execute("DELETE FROM tfrs") }
            conn.prepareStatement(
                "INSERT INTO tfrs (notam_id, type, name, city, state, facility, active, expires, data, loaded, seq, schedules) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?::jsonb) " +
                    // One FAA detail can repeat a NOTAM; the last one read stands
                    "ON CONFLICT (notam_id) DO UPDATE SET type = EXCLUDED.type, name = EXCLUDED.name, " +
                    "city = EXCLUDED.city, state = EXCLUDED.state, facility = EXCLUDED.facility, " +
                    "active = EXCLUDED.active, expires = EXCLUDED.expires, data = EXCLUDED.data, loaded = EXCLUDED.loaded, " +
                    "seq = EXCLUDED.seq, schedules = EXCLUDED.schedules"
            ).use { insert ->
                for ([seq, tfr] in tfrs.withIndex()) {
                    insert.setString(1, tfr.notamId)
                    insert.setString(2, tfr.type)
                    insert.setString(3, tfr.name)
                    insert.setString(4, tfr.city)
                    insert.setString(5, tfr.state)
                    insert.setString(6, tfr.facility)
                    insert.setTimestampOrNull(7, tfr.active)
                    insert.setTimestampOrNull(8, tfr.expires)
                    insert.setString(9, TfrJson.json.encodeToString(Tfr.serializer(), tfr))
                    insert.setTimestamp(10, Timestamp.from(now))
                    insert.setInt(11, seq)
                    insert.setString(12, tfr.schedules.takeIf { it.isNotEmpty() }?.let { TfrJson.json.encodeToString(it) })
                    insert.addBatch()
                }
                insert.executeBatch()
            }
            conn.prepareStatement(
                "INSERT INTO tfr_sync_state (id, last_load, count) VALUES (1, ?, ?) " +
                    "ON CONFLICT (id) DO UPDATE SET last_load = EXCLUDED.last_load, count = EXCLUDED.count"
            ).use {
                it.setTimestamp(1, Timestamp.from(now))
                it.setInt(2, tfrs.size)
                it.executeUpdate()
            }
            conn.commit()
        } catch (e: Exception) {
            conn.rollback()
            throw e
        }
    }

    fun count(): Int = connect().use { conn ->
        conn.createStatement().use { st -> st.executeQuery("SELECT count(*) FROM tfrs").use { it.next(); it.getInt(1) } }
    }

    private fun java.sql.PreparedStatement.setTimestampOrNull(index: Int, time: String?) {
        val instant = time?.let { runCatching { Instant.parse(it) }.getOrNull() }
        if (instant == null) setNull(index, Types.TIMESTAMP_WITH_TIMEZONE)
        else setTimestamp(index, Timestamp.from(instant))
    }
}
