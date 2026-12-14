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

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Loads the TFRs in src/test/resources/faa, a few of the FAA's, with their
 * list, and checks that tfr_list.xml is what load_tfr.pl wrote for them,
 * byte for byte, but for when it was written.
 */
class LoaderTest {
    private lateinit var server: HttpServer
    private val missing = HashSet<String>()

    @BeforeTest
    fun serve() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val body = if (path in missing) null else javaClass.getResourceAsStream("/faa$path")?.readBytes()
            if (body == null) {
                exchange.sendResponseHeaders(404, -1)
            } else {
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            exchange.close()
        }
        server.start()
    }

    @AfterTest
    fun stop() = server.stop(0)

    private val url get() = "http://127.0.0.1:${server.address.port}"

    private fun expected(timestamp: String) =
        javaClass.getResource("/expected_tfr_list.xml")!!.readText().replace("TIMESTAMP", timestamp)

    @Test
    fun writesWhatThePerlLoaderDid() {
        val dir = Files.createTempDirectory("tfr")
        val now = Instant.parse("2026-12-14T16:46:54.250Z")
        val result = Loader(FaaClient(url), dir).run(now)
        // Six listed, one twice
        assertEquals(Loader.Result(loaded = 5, failed = 0, written = true), result)
        assertEquals(expected("2026-12-14T16:46:54Z"), Files.readString(dir.resolve(Loader.LIST_FILE)))
        assertEquals("Loaded 5 TFRs", Files.readString(dir.resolve(Loader.CONTROL_FILE)))
    }

    @Test
    fun leavesOutATfrItCantGet() {
        missing += "/download/detail_6_2789.xml"
        val dir = Files.createTempDirectory("tfr")
        val result = Loader(FaaClient(url), dir).run()
        assertEquals(4, result.loaded)
        assertEquals(1, result.failed)
        val xml = Files.readString(dir.resolve(Loader.LIST_FILE))
        assertTrue("count=\"4\"" in xml)
        assertFalse("<NID>6/2789</NID>" in xml)
    }

    @Test
    fun keepsTheLastListWhenNoneLoad() {
        val dir = Files.createTempDirectory("tfr")
        Files.writeString(dir.resolve(Loader.LIST_FILE), "before")
        missing += listOf("6_2793", "6_2481", "6_2789", "6_2667", "1_5060").map { "/download/detail_$it.xml" }
        val result = Loader(FaaClient(url), dir).run()
        assertEquals(Loader.Result(0, 5, written = false), result)
        assertEquals("before", Files.readString(dir.resolve(Loader.LIST_FILE)))
    }
}
