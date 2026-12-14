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

/** A node of the TFR list's XML: an element or some text */
sealed interface XmlNode

class XmlText(val text: String) : XmlNode

/** An element, its attributes in the order they were set, and its children */
class XmlElement(val name: String) : XmlNode {
    val attributes = LinkedHashMap<String, String>()
    val children = ArrayList<XmlNode>()

    fun attr(name: String, value: Any) {
        attributes[name] = value.toString()
    }

    fun append(node: XmlNode) {
        children += node
    }

    /** Adds a child element holding [text] */
    fun appendText(name: String, text: String): XmlElement =
        XmlElement(name).also { it.append(XmlText(text)); append(it) }

    val hasChildren get() = children.isNotEmpty()

    /** Its text, when it has only text */
    val text: String? get() = children.singleOrNull()?.let { (it as? XmlText)?.text }

    fun child(name: String) = children.firstOrNull { it is XmlElement && it.name == name } as XmlElement?

    fun childrenNamed(name: String) = children.filterIsInstance<XmlElement>().filter { it.name == name }
}

/**
 * Writes XML as libxml2 does when asked to format it, as the Perl loader did,
 * so the file is the same byte for byte: an element of elements is indented
 * two spaces a level, one of text is on one line, and one with neither
 * closes itself.
 */
object XmlWriter {
    fun write(root: XmlElement): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        element(root, 0)
        append('\n')
    }

    private fun StringBuilder.element(e: XmlElement, depth: Int) {
        append('<').append(e.name)
        e.attributes.forEach { (name, value) -> append(' ').append(name).append("=\"").append(attribute(value)).append('"') }
        when {
            e.children.isEmpty() -> append("/>")
            // Text, or text among elements, isn't indented, as libxml2 has it
            e.children.any { it is XmlText } -> {
                append('>')
                e.children.forEach { child ->
                    when (child) {
                        is XmlText -> append(text(child.text))
                        is XmlElement -> element(child, 0)
                    }
                }
                append("</").append(e.name).append('>')
            }
            else -> {
                append('>')
                e.children.forEach { child ->
                    append('\n').append("  ".repeat(depth + 1))
                    element(child as XmlElement, depth + 1)
                }
                append('\n').append("  ".repeat(depth)).append("</").append(e.name).append('>')
            }
        }
    }

    private fun text(s: String) = buildString {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '\r' -> append("&#13;")
            else -> append(c)
        }
    }

    private fun attribute(s: String) = buildString {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\n' -> append("&#10;")
            '\r' -> append("&#13;")
            '\t' -> append("&#9;")
            else -> append(c)
        }
    }
}
