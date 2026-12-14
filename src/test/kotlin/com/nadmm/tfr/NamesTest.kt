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

class NamesTest {
    /** Names as Text::Autoformat's highlight case, and load_tfr.pl's AFB, gave them: in, a tab, out */
    @Test
    fun capitalizesAsThePerlLoaderDid() {
        val pairs = javaClass.getResource("/capitalize.tsv")!!.readText().lines().filter { it.isNotEmpty() }
        for (line in pairs) {
            val [input, output] = line.split('\t').map { it.replace("\\n", "\n") }
            assertEquals(output, Names.capitalize(input), "for \"$input\"")
        }
    }

    @Test
    fun typesAsTheAppShowsThem() {
        assertEquals("VIP", Names.tfrType("VIP"))
        assertEquals("Airshow", Names.tfrType("AIR SHOW/BALLOON"))
        assertEquals("Space Operations", Names.tfrType("SPACE OPERATIONS"))
        assertEquals("Hazards", Names.tfrType("HAZARDS"))
        assertNull(Names.tfrType(""))
        assertNull(Names.tfrType(null))
    }

    @Test
    fun readsHtmlReferences() {
        assertEquals("a b º \"c\" & d &bogus;", Html.decodeEntities("a&nbsp;b &#xBA; &quot;c&quot; &amp; d &bogus;"))
        assertEquals("Reason: TFR", TfrParser.htmlText("<b>Reason:</b>&nbsp; <i>TFR</i>&nbsp;"))
    }

    @Test
    fun coordinatesAndDistancesAsThePerlLoaderRoundedThem() {
        assertEquals("26.67972", TfrParser.parseCoord("26.67972222N"))
        assertEquals("-80.0575", TfrParser.parseCoord("80.05750000W"))
        assertNull(TfrParser.parseCoord("26.6797"))
        assertEquals("30", TfrParser.toNm("30", "NM"))
        assertEquals("1.08", TfrParser.toNm("2", "KM"))
        assertEquals("1.6", TfrParser.toNm("1.6", null))
        assertNull(TfrParser.toNm("1.6", "LEAGUE"))
    }
}
