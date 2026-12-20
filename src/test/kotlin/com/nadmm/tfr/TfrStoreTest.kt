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

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class TfrStoreTest {
    private lateinit var pg: EmbeddedPostgres
    private lateinit var store: TfrStore

    @BeforeTest
    fun start() {
        pg = EmbeddedPostgres.start()
        store = TfrStore { pg.postgresDatabase.connection }
        store.ensureSchema()
        // Twice is fine
        store.ensureSchema()
    }

    @AfterTest
    fun stop() = pg.close()

    private fun query(sql: String): List<List<String?>> = pg.postgresDatabase.connection.use { conn ->
        conn.createStatement().use { st ->
            st.executeQuery(sql).use { rs ->
                buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) }
            }
        }
    }

    @Test
    fun replacesTheTfrsWithTheLatest() {
        val first = Instant.parse("2026-12-14T16:00:00Z")
        store.replaceAll(listOf(
            Tfr("6/2793", type = "VIP", city = "Palm Beach", active = "2026-12-17T04:00:00Z"),
            Tfr("6/2789", type = "Hazards"),
        ), first)
        assertEquals(2, store.count())

        // The next load no longer lists 6/2789: it's gone
        val second = Instant.parse("2026-12-14T16:05:00Z")
        store.replaceAll(listOf(
            Tfr("6/2793", type = "VIP", maxAltitude = Altitude(17999, "MSL")),
            Tfr("1/5060", type = "Special"),
        ), second)
        // In the list's order
        assertEquals(listOf(listOf("6/2793"), listOf("1/5060")), query("SELECT notam_id FROM tfrs ORDER BY seq"))
        assertEquals(
            listOf(listOf("17999", "MSL")),
            query("SELECT data->'maxAltitude'->>'feet', data->'maxAltitude'->>'reference' FROM tfrs WHERE notam_id = '6/2793'"),
        )
        assertEquals(listOf(listOf("2")), query("SELECT count FROM tfr_sync_state"))
        assertEquals(listOf(listOf("2026-12-14 16:05:00+00")), query("SELECT last_load AT TIME ZONE 'UTC' || '+00' FROM tfr_sync_state"))
    }

    @Test
    fun plainRestDataIsIdenticalBeforeAndAfterTheScheduleColumnIsAdded() {
        val root = XmlElement("TFRList")
        val parser = TfrParser(root)
        parser.parse(javaClass.getResource("/faa/download/detail_6_2481.xml")!!.readBytes(), "Security")
        val now = Instant.parse("2026-12-20T02:22:19Z")
        val original = TfrJson.fromList(root)
        store.replaceAll(original, now)
        val before = query("select data from tfrs order by seq, notam_id")
        pg.postgresDatabase.connection.use { connection ->
            connection.createStatement().use { it.execute("ALTER TABLE tfrs DROP COLUMN schedules") }
        }
        val optIn = "select data, to_jsonb(tfrs)->'schedules' as schedules from tfrs order by seq, notam_id"
        assertEquals(before.single() + listOf(null), query(optIn).single())
        store.ensureSchema()
        // JDBC reads an absent key as SQL NULL and a present, unset column as JSON null.
        // Node's pg driver decodes both as null.
        assertEquals(before.single() + "null", query(optIn).single())
        store.replaceAll(TfrJson.fromList(root, parser.schedules), now)
        assertEquals(before, query("select data from tfrs order by seq, notam_id"))
        assertEquals(before.single().first(), query(optIn).single().first())
        assertEquals(
            listOf(listOf("Tuesday", "2027-03-14T13:00:00Z", "4")),
            query("SELECT schedules#>>'{4,dayCodes,0}', schedules#>>'{4,windows,0,dailyEnd}', " +
                "schedules#>>'{4,shapeIndices,0}' FROM tfrs")
        )
        store.replaceAll(original, now)
        assertEquals(before.single() + "null", query(optIn).single())
    }

    @Test
    fun keepsTheLastOfARepeatedNotam() {
        store.replaceAll(listOf(Tfr("6/2793", name = "First"), Tfr("6/2793", name = "Second")), Instant.now())
        assertEquals(listOf(listOf("Second")), query("SELECT name FROM tfrs"))
    }
}
