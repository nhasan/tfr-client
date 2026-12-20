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

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.math.RoundingMode
import javax.xml.parsers.SAXParserFactory

/**
 * Reads the FAA's TFR detail XML, AIXM 4.5, into the TFR list's elements,
 * appended to [root] in the order the source gives them: as the Perl loader,
 * load_tfr.pl, did, so the list is the same. One parser reads all of a run's
 * TFRs; like the Perl loader's, some of what it holds carries from one to
 * the next.
 */
class TfrParser(private val root: XmlElement) {
    // The element being read, and those it's in
    private val path = ArrayList<String>()
    private var text = StringBuilder()
    // The TFR's type, from the FAA's list, or null to find it in the text
    private var listType: String? = null

    // Each area group's altitudes, for the TFR's own MINALT and MAXALT
    private val valLower = ArrayList<String>()
    private val codeLower = ArrayList<String?>()
    private val uomLower = ArrayList<String?>()
    private val valUpper = ArrayList<String>()
    private val codeUpper = ArrayList<String?>()
    private val uomUpper = ArrayList<String?>()
    private var dateIndexYear = ""
    private var noSeqNo = ""
    private var inAreaGroup = false
    private var groups = 0

    // A merged area's points, for its SHAPE
    private val shapePoints = ArrayList<String>()
    private var avxLat: String? = null
    private var avxLon: String? = null

    // The area group being read, for its AREA
    private val areaAlt = HashMap<String, String>()
    private val areaTime = HashMap<String, String>()
    // Keep the full schedule separate from the first-window legacy XML projection.
    val schedules = mutableMapOf<XmlElement, MutableList<AreaSchedule>>()
    private val window = mutableMapOf<String, String>()
    private val areaDays = mutableListOf<String>()
    private val windowDays = mutableListOf<String>()
    private val windows = mutableListOf<ScheduleWindow>()
    private var scheduled: Boolean? = null
    private var areaIndex = 0
    private var shapeIndex = 0
    private var firstShape = 0
    private var areaName: String? = null
    private val areaParts = ArrayList<Part>()
    private var part = Part()
    private var vertex = HashMap<String, String>()
    private val partOp = HashMap<String, String>()
    private val aac = HashMap<String, String>()

    // What the TFR replaced, why it's there, and the FAA's page for it
    private var replacedId: String? = null
    private var replacedYear: Int? = null
    private var replacedSeq: String? = null
    private var replacedReason: String? = null
    private var purpose: String? = null
    private var html: String? = null

    private var tfr: XmlElement? = null

    private class Part(var id: String? = null, val vertices: MutableList<Map<String, String>> = ArrayList())

    /**
     * Reads one TFR's detail, of [type] as the FAA's list gives it, adding its
     * TFR to [root]. If the detail can't be read, the TFR it began is taken
     * away again, and the error is thrown.
     */
    fun parse(detail: ByteArray, type: String?) {
        listType = Names.tfrType(type)
        path.clear()
        try {
            val factory = SAXParserFactory.newInstance().apply {
                // The FAA's files have no DTD; nothing outside them is read
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            }
            factory.newSAXParser().parse(ByteArrayInputStream(detail), Handler())
        } catch (e: Exception) {
            tfr?.let {
                root.children.remove(it)
                schedules.remove(it)
            }
            throw e
        } finally {
            tfr = null
        }
    }

    private inner class Handler : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) =
            start(qName)

        override fun endElement(uri: String?, localName: String?, qName: String) = end(qName)

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }
    }

    private fun parentsEnd(vararg names: String): Boolean {
        if (path.size < names.size) return false
        for (i in 1..names.size) if (path[path.size - i] != names[names.size - i]) return false
        return true
    }

    private fun start(elem: String) {
        text = StringBuilder()
        path += elem
        when (elem) {
            "abdMergedArea" -> shapePoints.clear()
            "Avx" -> {
                avxLat = null
                avxLon = null
                vertex = HashMap()
            }
            "aseShapes" -> part = Part()
            "Aac" -> aac.clear()
            "Not" -> {
                tfr = XmlElement("TFR").also { root.append(it) }
                areaIndex = 0
                shapeIndex = 0
                replacedId = null
                replacedYear = null
                replacedSeq = null
                replacedReason = null
                purpose = null
                html = null
            }
            "ScheduleGroup" -> {
                window.clear()
                windowDays.clear()
            }
            "TFRAreaGroup" -> {
                inAreaGroup = true
                areaAlt.clear()
                areaTime.clear()
                areaDays.clear()
                windows.clear()
                scheduled = null
                firstShape = shapeIndex
                areaName = null
                areaParts.clear()
                partOp.clear()
            }
            "TfrNot" -> {
                valLower.clear(); codeLower.clear(); uomLower.clear()
                valUpper.clear(); codeUpper.clear(); uomUpper.clear()
                dateIndexYear = ""
                noSeqNo = ""
                inAreaGroup = false
                groups = 0
            }
        }
    }

    private fun end(elem: String) {
        // A point of a merged area: a child of Avx in abdMergedArea
        val mergedVertex = path.size >= 3 && path[path.size - 2] == "Avx" && path[path.size - 3] == "abdMergedArea"
        path.removeAt(path.size - 1)
        val raw = text.toString()

        if (inAreaGroup && DIST_VER.matches(elem)) areaAlt[elem] = raw
        val trimmed = raw.trim()
        if (inAreaGroup) when {
            parentsEnd("ScheduleGroup") -> {
                if (elem == "dayCode") windowDays += trimmed else window[elem] = trimmed
            }
            elem == "ScheduleGroup" -> {
                if (windows.isEmpty()) areaTime.putAll(window)
                windows += scheduleWindow()
            }
            parentsEnd("aseTFRArea") && elem == "dayCode" -> areaDays += trimmed
            parentsEnd("aseTFRArea") && elem == "isScheduledTfrArea" ->
                scheduled = trimmed.lowercase().toBooleanStrictOrNull()
        }

        when {
            inAreaGroup && parentsEnd("TFRAreaGroup", "aseTFRArea") && elem == "txtName" -> areaName = trimmed
            parentsEnd("aseShapes", "AseUid") && elem == "codeId" -> part.id = trimmed
            parentsEnd("aseShapes", "Abd", "Avx") && elem != "Frd" -> vertex[elem] = trimmed
            parentsEnd("aseShapes", "Abd", "Avx", "Frd") && elem == "txtRmk" -> vertex["navaid"] = trimmed
            parentsEnd("aseShapes", "Abd", "Avx", "Frd", "Ain") && elem == "valAngleBrg" -> vertex["bearing"] = trimmed
            parentsEnd("aseShapes", "Abd", "Avx", "Frd", "Ain") && elem.endsWith("Uid") -> vertex["ain"] = elem
            elem == "codeId" && path.isNotEmpty() && path.last().endsWith("Uid") &&
                parentsEnd("aseShapes", "Abd", "Avx", "Frd", "Ain", path.last()) -> vertex["ident"] = trimmed
            parentsEnd("aseShapes", "Abd", "Avx", "Frd", "Din") && (elem == "valDist" || elem == "uomDist") ->
                vertex[elem] = trimmed
            parentsEnd("aseShapes", "Abd", "Avx", "Frd", "Din") && elem.endsWith("Uid") -> vertex["din"] = elem
            parentsEnd("TFRAreaGroup", "Aac", "AacUid", "AseUidPar") && elem == "codeId" -> aac["par"] = trimmed
            parentsEnd("TFRAreaGroup", "Aac") && elem == "codeOpr" -> aac["op"] = trimmed
            parentsEnd("InstructionsGroup") && elem == "txtInstr" -> appendText("INSTRUCTION", trimmed)
            parentsEnd("NotUidMod") && elem == "dateIndexYear" -> {
                replacedYear = (perlInt(trimmed) % 10).toInt()
                return
            }
            parentsEnd("NotUidMod") && elem == "noSeqNo" -> {
                replacedSeq = trimmed
                return
            }
        }

        when {
            elem == "Avx" && parentsEnd("aseShapes", "Abd") -> part.vertices += HashMap(vertex)
            elem == "aseShapes" -> areaParts += part
            elem == "Aac" && aac["par"] != null && aac["op"] != null -> partOp[aac["par"]!!] = aac["op"]!!
            elem == "NotUidMod" && replacedYear != null && replacedSeq != null -> replacedId = "$replacedYear/$replacedSeq"
            elem == "txtDescrMod" -> replacedReason = trimmed
            elem == "txtDescrPurpose" -> purpose = trimmed
            elem == "Not" -> details()
        }

        val tfr = tfr
        when {
            mergedVertex && elem == "geoLat" -> avxLat = parseCoord(raw)
            mergedVertex && elem == "geoLong" -> avxLon = parseCoord(raw)
            elem == "Avx" && path.isNotEmpty() && path.last() == "abdMergedArea" -> {
                if (avxLat != null && avxLon != null) shapePoints += "$avxLat,$avxLon"
            }
            elem == "abdMergedArea" -> {
                if (shapePoints.size >= 3 && tfr != null) {
                    val shape = XmlElement("SHAPE")
                    setAreaAttrs(shape)
                    shape.append(XmlText(shapePoints.joinToString(" ")))
                    tfr.append(shape)
                    shapeIndex++
                }
                shapePoints.clear()
            }
            elem == "TFRAreaGroup" -> {
                val area = areaNode()
                if (tfr != null) {
                    if (area.hasChildren) tfr.append(area)
                    val index = if (area.hasChildren) areaIndex++ else null
                    if (windows.isNotEmpty() || areaDays.isNotEmpty() || scheduled == true) {
                        schedules.getOrPut(tfr) { mutableListOf() } += AreaSchedule(
                            areaIndex = index,
                            shapeIndices = (firstShape until shapeIndex).toList(),
                            scheduled = scheduled,
                            dayCodes = areaDays.toList(),
                            windows = windows.toList(),
                        )
                    }
                }
                inAreaGroup = false
                groups++
            }
            elem == "NotUid" -> tfr?.appendText("NID", "$dateIndexYear/$noSeqNo")
            elem == "dateEffective" && !inAreaGroup -> tfr?.appendText("ACTIVE", "${raw}Z")
            elem == "dateExpire" && !inAreaGroup -> tfr?.appendText("EXPIRES", "${raw}Z")
            elem == "valDistVerLower" -> valLower += raw
            elem == "codeDistVerLower" -> codeLower += raw
            elem == "uomDistVerLower" -> uomLower += raw
            elem == "valDistVerUpper" -> valUpper += raw
            elem == "codeDistVerUpper" -> codeUpper += raw
            elem == "uomDistVerUpper" -> uomUpper += raw
            elem == "dateIssued" -> {
                tfr?.appendText("CREATED", "${raw}Z")
                tfr?.appendText("MODIFIED", "${raw}Z")
            }
            elem == "dateIndexYear" -> dateIndexYear = (perlInt(raw) % 10).toString()
            elem == "noSeqNo" -> noSeqNo = raw
            elem == "txtLocalName" -> tfr?.appendText("NAME", raw)
            elem == "txtDescrUSNS" -> tfr?.appendText("SRC", raw)
            elem == "txtDescrModern" -> {
                html = raw
                val type = listType ?: TYPES.firstOrNull { raw.contains(">$it<") }
                if (type != null) tfr?.appendText("TYPE", type)
            }
            elem == "codeFacility" -> tfr?.appendText("FACILITY", raw)
            elem == "txtNameCity" -> tfr?.appendText("CITY", Names.capitalize(raw))
            elem == "txtNameUSState" -> tfr?.appendText("STATE", Names.capitalize(raw))
            elem == "codeCoordFacilityType" -> tfr?.appendText("FACILITYTYPE", raw)
            elem == "TfrNot" -> tfrAltitudes()
        }
    }

    /** The TFR's lowest and highest altitudes, across its area groups */
    private fun tfrAltitudes() {
        val lower = valLower.mapIndexed { i, v -> converted(v, uomLower.getOrNull(i)) }
        val upper = valUpper.mapIndexed { i, v -> converted(v, uomUpper.getOrNull(i)) }
        var minVal: String? = null
        var minCode: String? = null
        var maxVal: String? = null
        var maxCode: String? = null
        for (i in 0 until groups) {
            val low = lower.getOrNull(i) ?: ""
            val high = upper.getOrNull(i) ?: ""
            if (minVal == null || perlNumber(low) < perlNumber(minVal)) {
                minVal = low
                minCode = reference(codeLower.getOrNull(i))
            }
            if (maxVal == null || perlNumber(high) > perlNumber(maxVal)) {
                maxVal = high
                maxCode = reference(codeUpper.getOrNull(i))
            }
        }
        tfr?.appendText("MINALT", "${minVal.orEmpty()}${minCode.orEmpty()}")
        tfr?.appendText("MAXALT", "${maxVal.orEmpty()}${maxCode.orEmpty()}")
    }

    /** An altitude in feet: metres converted, flight levels in hundreds, feet as given */
    private fun converted(value: String, uom: String?): String = when (uom) {
        "M" -> perlInt(perlNumber(value) * FEET_PER_METER + 0.5).toString()
        "FL" -> number(perlNumber(value) * 100)
        else -> value
    }

    /** A above the ground (HEI), M above sea level (ALT, the default) */
    private fun reference(code: String?) = when (code ?: "ALT") {
        "HEI" -> "A"
        "ALT" -> "M"
        else -> code
    }

    private fun areaAltitude(which: String): String? {
        var value = areaAlt["valDistVer$which"] ?: return null
        val uom = areaAlt["uomDistVer$which"] ?: "FT"
        var code = areaAlt["codeDistVer$which"] ?: "ALT"
        val match = NUMBER.matchEntire(value) ?: return null
        var feet = match.groupValues[1].toDouble()
        if (uom == "M") {
            feet *= FEET_PER_METER
        } else if (uom == "FL") {
            feet *= 100
            code = "ALT"
        }
        value = perlInt(feet + 0.5).toString()
        return value + if (code == "HEI") "A" else "M"
    }

    private fun scheduleWindow(): ScheduleWindow {
        // An unsupported value must remain visible to the consumer as an invalid time.
        fun time(name: String) = window[name]?.let { if (DATE_TIME.matches(it)) "${it}Z" else it }
        return ScheduleWindow(
            active = time("dateEffective"),
            expires = time("dateExpire"),
            dailyStart = time("startTime"),
            dailyEnd = time("endTime"),
            separate = window["isTimeSeparate"]?.lowercase()?.toBooleanStrictOrNull(),
            dayCodes = windowDays.toList(),
        )
    }

    private fun setAreaAttrs(node: XmlElement) {
        areaAltitude("Lower")?.let { node.attr("minalt", it) }
        areaAltitude("Upper")?.let { node.attr("maxalt", it) }
        // In the order the Perl loader's sorted keys gave
        val attrs = sortedMapOf("active" to "dateEffective", "expires" to "dateExpire")
        if (areaTime["isTimeSeparate"] == "TRUE") {
            attrs["dailystart"] = "startTime"
            attrs["dailyend"] = "endTime"
        }
        for ((attr, source) in attrs) {
            val value = areaTime[source]
            if (value != null && DATE_TIME.matches(value)) node.attr(attr, "${value}Z")
        }
    }

    private fun areaNode(): XmlElement {
        val node = XmlElement("AREA")
        areaName?.takeIf { it.isNotEmpty() }?.let { node.attr("name", it) }
        setAreaAttrs(node)
        // The base part first, then those added, then those taken away; as given within each
        val rank = mapOf("BASE" to 0, "UNION" to 1, "SUBTR" to 2)
        val parts = areaParts.sortedBy { rank[partOp[it.id ?: ""] ?: "BASE"] ?: 1 }
        for (p in parts) {
            val partNode = XmlElement("PART")
            partNode.attr("op", partOp[p.id ?: ""] ?: "BASE")
            p.vertices.forEach { v -> vertexNode(v)?.let(partNode::append) }
            if (partNode.hasChildren) node.append(partNode)
        }
        return node
    }

    private fun vertexNode(v: Map<String, String>): XmlElement? {
        val type = v["codeType"] ?: ""
        val node: XmlElement
        val lat: String?
        val lon: String?
        when (type) {
            "CIR" -> {
                node = XmlElement("CIRCLE")
                lat = parseCoord(v["geoLat"] ?: v["geoLatArc"])
                lon = parseCoord(v["geoLong"] ?: v["geoLongArc"])
            }
            "CWA", "CCA" -> {
                node = XmlElement("ARC")
                node.attr("dir", if (type == "CWA") "CW" else "CCW")
                lat = parseCoord(v["geoLatArc"] ?: v["geoLat"])
                lon = parseCoord(v["geoLongArc"] ?: v["geoLong"])
            }
            else -> {
                node = XmlElement("POINT")
                lat = parseCoord(v["geoLat"])
                lon = parseCoord(v["geoLong"])
            }
        }
        if (lat == null || lon == null) return null
        node.attr("lat", lat)
        node.attr("lon", lon)
        if (type != "GRC") toNm(v["valRadiusArc"], v["uomRadiusArc"])?.let { node.attr("radius", it) }
        val distance = toNm(v["valDist"], v["uomDist"])
        val bearing = v["bearing"]?.let { NUMBER.matchEntire(it) }
        if (v["ident"] != null && bearing != null && distance != null) {
            v["navaid"]?.takeIf { it.isNotEmpty() && it != "0" }?.let { node.attr("navaid", Names.capitalize(it)) }
            val ain = v["ain"] ?: ""
            val din = v["din"] ?: ""
            val navtype = when {
                ain == "VorUid" && din == "TcnUid" -> "VORTAC"
                ain == "TcnUid" -> "TACAN"
                ain == "VorUid" && din == "DmeUid" -> "VOR/DME"
                ain == "VorUid" -> "VOR"
                ain == "NdbUid" && din == "DmeUid" -> "NDB/DME"
                ain == "NdbUid" -> "NDB"
                else -> null
            }
            navtype?.let { node.attr("navtype", it) }
            node.attr("ident", v["ident"]!!)
            node.attr("bearing", perlInt(bearing.groupValues[1].toDouble() + 0.5) % 360)
            node.attr("distance", distance)
        }
        return node
    }

    /** What the FAA's page for the TFR says that its AIXM doesn't */
    private fun details() {
        appendText("REASON", htmlField("Reason for NOTAM") ?: purpose)
        htmlField("ARTCC")?.let { ARTCC.matchEntire(it) }?.let { appendText("FACILITYNAME", it.groupValues[1]) }
        appendText("AUTHORITY", htmlField("Authority"))
        replacedId?.let { id ->
            val replaced = appendText("REPLACED", id)
            replacedReason?.takeIf { it.isNotEmpty() }?.let { replaced?.attr("reason", it) }
        }
        html?.let { NOT_COVERED.find(it) }?.let { appendText("RESTRICTION", htmlText(it.groupValues[1])) }
    }

    private fun htmlField(label: String): String? {
        val source = html ?: return null
        val pattern = Regex(
            ">\\s*" + Regex.escape(label) + "\\s*:\\s*</font>\\s*</TD>\\s*<TD[^>]*>\\s*<font[^>]*>(.*?)</font>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        return pattern.find(source)?.let { htmlText(it.groupValues[1]) }
    }

    private fun appendText(name: String, value: String?): XmlElement? {
        if (value.isNullOrEmpty()) return null
        return tfr?.appendText(name, value)
    }

    companion object {
        private const val FEET_PER_METER = 3.28084
        private val TYPES = listOf("Special", "Security", "Space Operations", "VIP", "Hazards", "Airshow")
        private val DIST_VER = Regex("(?:val|uom|code)DistVer(?:Lower|Upper)")
        private val NUMBER = Regex("\\s*(\\d+(?:\\.\\d+)?)\\s*")
        private val COORD = Regex("\\s*([0-9.]+)\\s*([NSEW])\\s*")
        private val DATE_TIME = Regex("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d")
        private val ARTCC = Regex("\\w+\\s+-\\s+(.+)")
        private val NOT_COVERED = Regex(">\\s*(No [^<>]*? covered by this NOTAM[^<>]*?)\\s*<", RegexOption.IGNORE_CASE)
        private val PER_NM = mapOf("NM" to 1.0, "KM" to 1.852, "M" to 1852.0, "FT" to 6076.12, "MI" to 1.15078)

        /** A latitude or longitude, such as 26.6797N, in degrees to five places: 26.67972 */
        fun parseCoord(coord: String?): String? {
            val match = coord?.let { COORD.matchEntire(it) } ?: return null
            var value = match.groupValues[1].toDoubleOrNull() ?: return null
            if (match.groupValues[2] == "S" || match.groupValues[2] == "W") value = -value
            return rounded(value, 5)
        }

        /** A distance in nautical miles to two places, from [uom], NM if none */
        fun toNm(value: String?, uom: String?): String? {
            val match = value?.let { NUMBER.matchEntire(it) } ?: return null
            val factor = PER_NM[(uom ?: "NM").uppercase()] ?: return null
            return rounded(match.groupValues[1].toDouble() / factor, 2)
        }

        /** As Perl's sprintf("%.Nf") + 0 writes it: 26.67972, 1.6, 30 */
        private fun rounded(value: Double, places: Int): String =
            BigDecimal(value).setScale(places, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()
                .let { if (it == "-0") "0" else it }

        /** A number as Perl writes it: 30 rather than 30.0 */
        private fun number(value: Double): String =
            if (value == Math.floor(value) && !value.isInfinite()) value.toLong().toString() else value.toString()

        /** Perl's int(): towards zero */
        private fun perlInt(value: Double): Long = value.toLong()

        private fun perlInt(text: String): Long = perlNumber(text).toLong()

        /** Text as Perl reads it as a number: its leading number, 0 if none */
        private fun perlNumber(text: String): Double =
            Regex("^\\s*[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?").find(text)?.value?.trim()?.toDoubleOrNull() ?: 0.0

        /** Text from the FAA's HTML: its tags taken out, its entities read, its spaces made one */
        fun htmlText(html: String): String? {
            // Perl's \s, on the Unicode text XML::Parser gives, takes in the no-break space &nbsp; becomes
            val text = Html.decodeEntities(html.replace(Regex("<[^>]+>"), " "))
                .replace(Regex("(?U)\\s+"), " ").replace(Regex("(?U)^\\s+|\\s+$"), "")
            return text.ifEmpty { null }
        }
    }
}
