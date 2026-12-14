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

/** Names and types as the TFR list shows them, as the Perl loader wrote them */
object Names {
    /** Words left in lower case but first or last, as Text::Autoformat's highlight case has them */
    private val SMALL = setOf(
        "a", "an", "and", "are", "as", "at", "but", "by", "ere", "for", "from", "in", "into", "is", "of",
        "on", "onto", "or", "over", "per", "than", "that", "the", "to", "until", "unto", "upon", "via",
        "with", "while", "whilst", "within", "without",
    )
    private val WORD = Regex("\\p{L}[\\p{L}']*")
    private val AFB = Regex("\\s+(Afb)\\s+")
    /** Text::Autoformat's right margin: longer names break over lines */
    private const val WIDTH = 72

    /**
     * A name in capitals, such as a city or a navaid, as a title: GRAND FORKS
     * AFB reads Grand Forks AFB, DISTRICT OF COLUMBIA District of Columbia.
     * Each run of letters is a word, so WINSTON-SALEM reads Winston-Salem
     * and 3RD 3Rd, while O'HARE reads O'hare, as the Perl loader had them.
     */
    fun capitalize(name: String): String {
        val words = WORD.findAll(name).toList()
        val cased = StringBuilder(name)
        words.forEachIndexed { i, match ->
            val lower = match.value.lowercase()
            val word = if (lower in SMALL && i != 0 && i != words.lastIndex) lower
            else lower.replaceFirstChar { it.uppercaseChar() }
            cased.setRange(match.range.first, match.range.last + 1, word)
        }
        // Reflowed, as Text::Autoformat does, then AFB, which it can't know
        val text = wrap(cased.toString().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) + "\n"
        return AFB.replace(text) { " ${it.groupValues[1].uppercase()} " }.trim()
    }

    private fun wrap(words: List<String>): String {
        val lines = ArrayList<StringBuilder>()
        for (word in words) {
            val line = lines.lastOrNull()
            if (line == null || line.length + 1 + word.length > WIDTH) lines += StringBuilder(word)
            else line.append(' ').append(word)
        }
        return lines.joinToString("\n")
    }

    /**
     * A TFR's type as the FAA's list gives it, as the app shows it: VIP stays,
     * AIR SHOW/BALLOON reads Airshow, and others read as words, SPACE
     * OPERATIONS as Space Operations. Null when there's none.
     */
    fun tfrType(type: String?): String? = when {
        type.isNullOrEmpty() -> null
        type == "VIP" -> "VIP"
        type.startsWith("AIR SHOW") -> "Airshow"
        else -> type.split(' ').joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.uppercaseChar() } }
    }
}
