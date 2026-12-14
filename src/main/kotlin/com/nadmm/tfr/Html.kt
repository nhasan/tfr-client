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

/** HTML's character references, as the FAA's TFR pages use them */
object Html {
    /** Latin-1's named characters, &nbsp; to &yuml;, U+00A0 to U+00FF in order */
    private val LATIN_1 = (
        "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 " +
            "sup3 acute micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc " +
            "Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve " +
            "Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig agrave aacute " +
            "acirc atilde auml aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde " +
            "ograve oacute ocirc otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml"
        ).split(' ')

    private val NAMED: Map<String, String> = buildMap {
        LATIN_1.forEachIndexed { i, name -> put(name, (0xA0 + i).toChar().toString()) }
        put("amp", "&"); put("lt", "<"); put("gt", ">"); put("quot", "\""); put("apos", "'")
        put("ndash", "–"); put("mdash", "—"); put("lsquo", "‘"); put("rsquo", "’")
        put("ldquo", "“"); put("rdquo", "”"); put("bull", "•"); put("hellip", "…")
        put("trade", "™"); put("euro", "€")
    }

    private val REFERENCE = Regex("&(#[xX][0-9a-fA-F]+|#\\d+|[A-Za-z][A-Za-z0-9]*);")

    /** [text] with its character references read, as HTML::Entities' decode_entities does; unknown ones left */
    fun decodeEntities(text: String): String = REFERENCE.replace(text) { match ->
        val ref = match.groupValues[1]
        when {
            ref.startsWith("#x") || ref.startsWith("#X") -> codePoint(ref.substring(2).toIntOrNull(16)) ?: match.value
            ref.startsWith("#") -> codePoint(ref.substring(1).toIntOrNull()) ?: match.value
            else -> NAMED[ref] ?: match.value
        }
    }

    private fun codePoint(value: Int?): String? =
        value?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
}
