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

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** A TFR in the FAA's list: its NOTAM number, such as 6/2992, and its type, such as VIP */
data class ListedTfr(val notamId: String, val type: String?)

/** The FAA's TFR site, tfr.faa.gov: its list of TFRs, and each one's detail */
class FaaClient(private val baseUrl: String = DEFAULT_URL) {
    private val http = HttpClient.newBuilder()
        .connectTimeout(TIMEOUT)
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    /** The TFRs listed, in the list's order; those without a NOTAM number left out */
    fun list(): List<ListedTfr> {
        val body = get("$baseUrl/tfrapi/getTfrList").toString(Charsets.UTF_8)
        val array = Json.parseToJsonElement(body) as? JsonArray ?: throw IOException("The TFR list isn't a list")
        return array.mapNotNull { entry ->
            val fields = entry as? JsonObject ?: return@mapNotNull null
            val id = (fields["notam_id"] as? JsonPrimitive)?.content
            // As the Perl loader skipped it: none, empty or 0
            if (id.isNullOrEmpty() || id == "0") return@mapNotNull null
            ListedTfr(id, (fields["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content)
        }
    }

    /** A TFR's detail, its AIXM XML, by its NOTAM number */
    fun detail(notamId: String): ByteArray = get(detailUrl(notamId))

    fun detailUrl(notamId: String) = "$baseUrl/download/detail_${notamId.replace('/', '_')}.xml"

    private fun get(url: String): ByteArray {
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(TIMEOUT)
            .header("User-Agent", "FlightIntel tfr-client")
            .GET()
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofByteArray())
        if (response.statusCode() !in 200..299) throw IOException("HTTP ${response.statusCode()}")
        return response.body()
    }

    companion object {
        const val DEFAULT_URL = "https://tfr.faa.gov"
        private val TIMEOUT: Duration = Duration.ofSeconds(30)
    }
}
