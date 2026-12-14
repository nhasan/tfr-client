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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TfrJsonTest {
    private fun list(): XmlElement {
        val root = XmlElement("TFRList")
        val tfr = XmlElement("TFR").also(root::append)
        tfr.appendText("NID", "6/2793")
        tfr.appendText("TYPE", "VIP")
        tfr.appendText("MINALT", "0A")
        tfr.appendText("MAXALT", "17999M")
        tfr.appendText("INSTRUCTION", "A. FIRST")
        tfr.appendText("INSTRUCTION", "B. SECOND")
        tfr.appendText("REPLACED", "6/2700").attr("reason", "Changed times")
        XmlElement("SHAPE").also(tfr::append).apply {
            attr("minalt", "0A"); attr("maxalt", "3000M")
            append(XmlText("26.1,-80.2 26.2,-80.3 26.3,-80.1"))
        }
        val area = XmlElement("AREA").also(tfr::append).apply {
            attr("name", "Area A"); attr("dailystart", "2026-12-17T13:00:00Z")
        }
        XmlElement("PART").also(area::append).apply {
            attr("op", "SUBTR")
            append(XmlElement("CIRCLE").apply {
                attr("lat", "26.67972"); attr("lon", "-80.0575"); attr("radius", "2")
                attr("navaid", "Palm Beach"); attr("navtype", "VORTAC"); attr("ident", "PBI")
                attr("bearing", "94"); attr("distance", "1.6")
            })
            append(XmlElement("ARC").apply { attr("dir", "CCW"); attr("lat", "26"); attr("lon", "-80") })
        }
        // No NOTAM number: left out
        XmlElement("TFR").also(root::append).appendText("NAME", "Nameless")
        return root
    }

    @Test
    fun readsTheListsElements() {
        val tfrs = TfrJson.fromList(list())
        assertEquals(1, tfrs.size)
        val tfr = tfrs.single()
        assertEquals(Altitude(0, "AGL"), tfr.minAltitude)
        assertEquals(Altitude(17999, "MSL"), tfr.maxAltitude)
        assertEquals(listOf("A. FIRST", "B. SECOND"), tfr.instructions)
        assertEquals(Replaced("6/2700", "Changed times"), tfr.replaced)
        assertEquals(listOf(listOf(26.1, -80.2), listOf(26.2, -80.3), listOf(26.3, -80.1)), tfr.shapes.single().points)
        val part = tfr.areas.single().parts.single()
        assertEquals("SUBTR", part.op)
        assertEquals(
            Vertex("CIRCLE", 26.67972, -80.0575, radiusNm = 2.0, navaid = "Palm Beach", navaidType = "VORTAC",
                ident = "PBI", bearing = 94, distanceNm = 1.6),
            part.vertices[0],
        )
        assertEquals(Vertex("ARC", 26.0, -80.0, direction = "CCW"), part.vertices[1])
        assertEquals("2026-12-17T13:00:00Z", tfr.areas.single().dailyStart)
    }

    @Test
    fun leavesOutWhatIsntThere() {
        val json = TfrJson.json.encodeToString(Tfr.serializer(), Tfr(notamId = "1/5060", type = "Special"))
        assertEquals("""{"notamId":"1/5060","type":"Special"}""", json)
        assertNull(TfrJson.altitude(""))
        assertNull(TfrJson.altitude(null))
    }
}
