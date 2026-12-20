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

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

/** An altitude in feet, above sea level (MSL) or the ground (AGL) */
@Serializable
data class Altitude(val feet: Long, val reference: String)

/** The TFR it replaced, and why, when it replaced one */
@Serializable
data class Replaced(val notamId: String, val reason: String? = null)

/** A point of an area's outline: a point, a circle around it, or the centre of an arc */
@Serializable
data class Vertex(
    /** POINT, CIRCLE or ARC */
    val kind: String,
    val lat: Double,
    val lon: Double,
    val radiusNm: Double? = null,
    /** An arc's way round: CW or CCW */
    val direction: String? = null,
    /** The navaid it's given from, such as PBI094001.6: its name, type, ident, bearing and distance */
    val navaid: String? = null,
    val navaidType: String? = null,
    val ident: String? = null,
    val bearing: Int? = null,
    val distanceNm: Double? = null,
)

/** Part of an area: its base, or one added to or taken from it (BASE, UNION or SUBTR) */
@Serializable
data class Part(val op: String, val vertices: List<Vertex>)

/** One FAA ScheduleGroup. Dates and clock times are UTC. */
@Serializable
data class ScheduleWindow(
    val active: String? = null,
    val expires: String? = null,
    val dailyStart: String? = null,
    val dailyEnd: String? = null,
    val separate: Boolean? = null,
    val dayCodes: List<String> = emptyList(),
)

/** Indexes are zero-based in the existing REST arrays. Some groups have no geometry. */
@Serializable
data class AreaSchedule(
    val areaIndex: Int? = null,
    val shapeIndices: List<Int> = emptyList(),
    val scheduled: Boolean? = null,
    val dayCodes: List<String> = emptyList(),
    val windows: List<ScheduleWindow> = emptyList(),
)

/** An area of a TFR, its limits and times, and its parts */
@Serializable
data class Area(
    val name: String? = null,
    val minAltitude: Altitude? = null,
    val maxAltitude: Altitude? = null,
    val active: String? = null,
    val expires: String? = null,
    /** The hours it's in effect each day, when it's only some of each day */
    val dailyStart: String? = null,
    val dailyEnd: String? = null,
    val parts: List<Part> = emptyList(),
)

/** An area's outline, merged by the FAA, as points: [lat, lon] each */
@Serializable
data class Shape(
    val minAltitude: Altitude? = null,
    val maxAltitude: Altitude? = null,
    val active: String? = null,
    val expires: String? = null,
    val dailyStart: String? = null,
    val dailyEnd: String? = null,
    val points: List<List<Double>> = emptyList(),
)

/** A TFR as FlightIntel-api serves it: what tfr_list.xml has, in a form apps can read directly */
@Serializable
data class Tfr(
    val notamId: String,
    val name: String? = null,
    val type: String? = null,
    val city: String? = null,
    val state: String? = null,
    val facility: String? = null,
    val facilityType: String? = null,
    val facilityName: String? = null,
    val created: String? = null,
    val modified: String? = null,
    val active: String? = null,
    val expires: String? = null,
    val minAltitude: Altitude? = null,
    val maxAltitude: Altitude? = null,
    val reason: String? = null,
    val authority: String? = null,
    val restriction: String? = null,
    val replaced: Replaced? = null,
    val instructions: List<String> = emptyList(),
    /** The NOTAM's text, as issued */
    val text: String? = null,
    val shapes: List<Shape> = emptyList(),
    val areas: List<Area> = emptyList(),
    /** Stored separately so even the original API can keep serving its exact JSON. */
    @Transient val schedules: List<AreaSchedule> = emptyList(),
)

/** The TFR list's elements as [Tfr]s */
object TfrJson {
    val json = Json {
        explicitNulls = false
        encodeDefaults = false
    }

    private val ALTITUDE = Regex("(\\d+)([AM])")

    fun fromList(
        root: XmlElement, schedules: Map<XmlElement, List<AreaSchedule>> = emptyMap(),
    ): List<Tfr> = root.childrenNamed("TFR").mapNotNull { node ->
        fromTfr(node)?.copy(schedules = schedules[node].orEmpty())
    }

    fun fromTfr(tfr: XmlElement): Tfr? {
        fun text(name: String) = tfr.child(name)?.text?.takeIf { it.isNotEmpty() }
        val notamId = text("NID") ?: return null
        return Tfr(
            notamId = notamId,
            name = text("NAME"),
            type = text("TYPE"),
            city = text("CITY"),
            state = text("STATE"),
            facility = text("FACILITY"),
            facilityType = text("FACILITYTYPE"),
            facilityName = text("FACILITYNAME"),
            created = text("CREATED"),
            modified = text("MODIFIED"),
            active = text("ACTIVE"),
            expires = text("EXPIRES"),
            minAltitude = altitude(text("MINALT")),
            maxAltitude = altitude(text("MAXALT")),
            reason = text("REASON"),
            authority = text("AUTHORITY"),
            restriction = text("RESTRICTION"),
            replaced = tfr.child("REPLACED")?.let { r -> r.text?.let { Replaced(it, r.attributes["reason"]) } },
            instructions = tfr.childrenNamed("INSTRUCTION").mapNotNull { it.text },
            text = text("SRC"),
            shapes = tfr.childrenNamed("SHAPE").map(::shape),
            areas = tfr.childrenNamed("AREA").map(::area),
        )
    }

    /** 17999M as 17,999 ft MSL, 0A as the ground */
    fun altitude(text: String?): Altitude? {
        val match = text?.let { ALTITUDE.matchEntire(it.trim()) } ?: return null
        return Altitude(match.groupValues[1].toLong(), if (match.groupValues[2] == "A") "AGL" else "MSL")
    }

    private fun shape(e: XmlElement) = Shape(
        minAltitude = altitude(e.attributes["minalt"]),
        maxAltitude = altitude(e.attributes["maxalt"]),
        active = e.attributes["active"],
        expires = e.attributes["expires"],
        dailyStart = e.attributes["dailystart"],
        dailyEnd = e.attributes["dailyend"],
        points = e.text.orEmpty().split(' ').mapNotNull { point ->
            val [lat, lon] = point.split(',').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 }
                ?: return@mapNotNull null
            listOf(lat, lon)
        },
    )

    private fun area(e: XmlElement) = Area(
        name = e.attributes["name"],
        minAltitude = altitude(e.attributes["minalt"]),
        maxAltitude = altitude(e.attributes["maxalt"]),
        active = e.attributes["active"],
        expires = e.attributes["expires"],
        dailyStart = e.attributes["dailystart"],
        dailyEnd = e.attributes["dailyend"],
        parts = e.childrenNamed("PART").map { part ->
            Part(part.attributes["op"] ?: "BASE", part.children.filterIsInstance<XmlElement>().mapNotNull(::vertex))
        },
    )

    private fun vertex(e: XmlElement): Vertex? {
        val a = e.attributes
        return Vertex(
            kind = e.name,
            lat = a["lat"]?.toDoubleOrNull() ?: return null,
            lon = a["lon"]?.toDoubleOrNull() ?: return null,
            radiusNm = a["radius"]?.toDoubleOrNull(),
            direction = a["dir"],
            navaid = a["navaid"],
            navaidType = a["navtype"],
            ident = a["ident"],
            bearing = a["bearing"]?.toIntOrNull(),
            distanceNm = a["distance"]?.toDoubleOrNull(),
        )
    }
}
