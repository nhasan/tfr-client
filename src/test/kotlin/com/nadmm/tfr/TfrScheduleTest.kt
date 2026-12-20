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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TfrScheduleTest {
    private val clear get() = javaClass.getResource("/faa/download/detail_6_2481.xml")!!.readBytes()

    @Test
    fun keepsWeekdaysOnTheRightAreaInTheFaaDetail() {
        val root = XmlElement("TFRList")
        val parser = TfrParser(root)
        parser.parse(clear, "Security")
        val original = TfrJson.fromList(root).single()
        val notice = TfrJson.fromList(root, parser.schedules).single()
        assertEquals(5, notice.schedules.size)
        assertTrue(notice.schedules.take(4).all { it.dayCodes.isEmpty() && it.scheduled == false })
        val e = notice.schedules.last()
        assertEquals(4, e.areaIndex)
        assertEquals(listOf(4), e.shapeIndices)
        assertEquals(true, e.scheduled)
        assertEquals(listOf("Tuesday", "Thursday", "Saturday"), e.dayCodes)
        assertEquals(true, e.windows.single().separate)
        assertEquals("2026-11-01T11:00:00Z", e.windows.single().dailyStart)
        assertEquals("2027-03-14T13:00:00Z", e.windows.single().dailyEnd)
        assertEquals("Area E", notice.areas[e.areaIndex!!].name)
        assertEquals(TfrJson.json.encodeToString(original), TfrJson.json.encodeToString(notice))
        assertFalse("schedules" in TfrJson.json.encodeToString(notice))
    }

    @Test
    fun preservesMultipleWindowsWithoutDuplicatingShapesOrChangingTheFirstWindow() {
        val root = XmlElement("TFRList")
        val parser = TfrParser(root)
        val triangle = """
            <abdMergedArea>
              <Avx><geoLat>38N</geoLat><geoLong>77W</geoLong></Avx>
              <Avx><geoLat>39N</geoLat><geoLong>77W</geoLong></Avx>
              <Avx><geoLat>38N</geoLat><geoLong>76W</geoLong></Avx>
            </abdMergedArea>
        """.trimIndent()
        val detail = """
            <Not><NotUid><dateIndexYear>2026</dateIndexYear><noSeqNo>1234</noSeqNo></NotUid>
              <TfrNot>
                <txtLocalName>Test windows</txtLocalName>
                <dateIssued>2026-12-19T00:00:00</dateIssued>
                <dateEffective>2026-12-20T10:00:00</dateEffective>
                <dateExpire>2026-12-28T18:00:00</dateExpire>
                <txtDescrModern>Test</txtDescrModern>
                <TFRAreaGroup>
                  <aseTFRArea><txtName>A</txtName><isScheduledTfrArea>TRUE</isScheduledTfrArea>
                    <codeDistVerLower>HEI</codeDistVerLower>
                    <valDistVerLower>0</valDistVerLower><uomDistVerLower>FT</uomDistVerLower>
                    <codeDistVerUpper>ALT</codeDistVerUpper>
                    <valDistVerUpper>4500</valDistVerUpper><uomDistVerUpper>FT</uomDistVerUpper>
                    <dayCode>Daily</dayCode>
                    <ScheduleGroup>
                      <isTimeSeparate>FALSE</isTimeSeparate>
                      <dateEffective>2026-12-20T10:00:00</dateEffective><dateExpire>2026-12-20T12:00:00</dateExpire>
                    </ScheduleGroup>
                    <ScheduleGroup><dayCode>Monday</dayCode><dayCode>Friday</dayCode>
                      <isTimeSeparate>TRUE</isTimeSeparate>
                      <dateEffective>2026-12-21T20:30:00</dateEffective><dateExpire>2026-12-26T02:00:00</dateExpire>
                      <startTime>2026-12-21T20:30:00</startTime><endTime>2026-12-26T02:00:00</endTime>
                    </ScheduleGroup>
                  </aseTFRArea>
                  $triangle
                  $triangle
                  <aseShapes><Abd><Avx><codeType>CIR</codeType><geoLat>38N</geoLat><geoLong>77W</geoLong>
                    <valRadiusArc>1</valRadiusArc></Avx></Abd></aseShapes>
                </TFRAreaGroup>
                <TFRAreaGroup>
                  <aseTFRArea><ScheduleGroup><dateEffective>2026-12-27T13:00:00</dateEffective></ScheduleGroup></aseTFRArea>
                </TFRAreaGroup>
              </TfrNot>
            </Not>
        """.trimIndent()
        parser.parse(detail.toByteArray(), "VIP")
        parser.parse(clear, "Security")
        val [notice, other] = TfrJson.fromList(root, parser.schedules)
        val [a, unmapped] = notice.schedules
        assertEquals(0, a.areaIndex)
        assertEquals(listOf(0, 1), a.shapeIndices)
        assertEquals(listOf("Daily"), a.dayCodes)
        assertEquals(2, notice.shapes.size)
        assertEquals(Altitude(0, "AGL"), notice.minAltitude)
        assertEquals(Altitude(4500, "MSL"), notice.maxAltitude)
        assertEquals("2026-12-20T12:00:00Z", notice.areas.single().expires)
        assertTrue(notice.shapes.all { it.active == "2026-12-20T10:00:00Z" && it.dailyStart == null })
        val [first, second] = a.windows
        assertEquals("2026-12-20T12:00:00Z", first.expires)
        assertEquals(emptyList(), first.dayCodes)
        assertEquals(listOf("Monday", "Friday"), second.dayCodes)
        assertEquals("2026-12-21T20:30:00Z", second.active)
        assertEquals("2026-12-26T02:00:00Z", second.dailyEnd)
        assertNull(unmapped.areaIndex)
        assertTrue(unmapped.shapeIndices.isEmpty())
        assertTrue(unmapped.dayCodes.isEmpty())
        assertEquals("2026-12-27T13:00:00Z", unmapped.windows.single().active)
        assertTrue(unmapped.windows.single().dayCodes.isEmpty())
        assertEquals(0, other.schedules.first().areaIndex)
        assertEquals(listOf(0), other.schedules.first().shapeIndices)
        val xml = XmlWriter.write(root)
        assertFalse("2026-12-21T20:30:00" in xml)
        assertFalse("Monday" in xml)
    }
}
