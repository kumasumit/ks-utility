package com.ks.utility.file.doc

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamReader

internal class SizeLimitException(val actualBytes: Long, val limitBytes: Long) :
    RuntimeException("Size limit exceeded: $actualBytes > $limitBytes")

internal class XxeSecurityException(message: String) : SecurityException(message)

/**
 * Hardened JDK XML factory utilities disabling DTDs, DOCTYPE declarations, external entities,
 * XInclude, and external schema/DTD access for XXE-free OOXML parsing.
 */
internal object SafeXml {
    private val DOCTYPE_REGEX = Regex("""<!(?:DOCTYPE|ENTITY)\b""", RegexOption.IGNORE_CASE)

    fun newInputFactory(): XMLInputFactory {
        val factory = XMLInputFactory.newInstance()
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false)
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false)
        // Optional Xerces/SJSXP properties supported by some JDK XML implementations.
        runCatching { factory.setProperty("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
        runCatching { factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "") }
        return factory
    }

    fun newDocumentBuilderFactory(): DocumentBuilderFactory {
        val dbf = DocumentBuilderFactory.newInstance()
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        dbf.setFeature("http://xml.org/sax/features/external-general-entities", false)
        dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        dbf.isXIncludeAware = false
        dbf.isExpandEntityReferences = false
        dbf.isNamespaceAware = true
        dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
        return dbf
    }

    /**
     * Opens a hardened StAX [XMLStreamReader] over [xmlBytes], explicitly rejecting any DOCTYPE,
     * DTD, or ENTITY declaration before or during streaming.
     */
    fun openReader(xmlBytes: ByteArray): XMLStreamReader {
        // Inspect the XML head (and full payload for small files) so <!DOCTYPE / <!ENTITY are never silently skipped.
        val sample = String(xmlBytes, 0, minOf(xmlBytes.size, 65_536), Charsets.UTF_8)
        if (DOCTYPE_REGEX.containsMatchIn(sample)) {
            throw XxeSecurityException("XML DOCTYPE/ENTITY declarations are disallowed")
        }
        if (xmlBytes.size > 65_536) {
            val fullCheck = String(xmlBytes, Charsets.UTF_8)
            if (DOCTYPE_REGEX.containsMatchIn(fullCheck)) {
                throw XxeSecurityException("XML DOCTYPE/ENTITY declarations are disallowed")
            }
        }
        return newInputFactory().createXMLStreamReader(ByteArrayInputStream(xmlBytes))
    }

    /** Advances [reader] while rejecting any DTD or non-predefined entity reference events. */
    fun nextSafeEvent(reader: XMLStreamReader): Int {
        val event = reader.next()
        if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE || event == XMLStreamConstants.ENTITY_DECLARATION) {
            throw XxeSecurityException("Disallowed XML DTD/entity event: $event")
        }
        return event
    }
}

/** Reads [input] into memory up to [maxBytes], throwing [SizeLimitException] immediately if exceeded. */
internal fun readBoundedBytes(input: InputStream, maxBytes: Long): ByteArray {
    val buffer = ByteArray(16 * 1024)
    val out = ByteArrayOutputStream()
    var total = 0L
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        if (total > maxBytes) {
            throw SizeLimitException(total, maxBytes)
        }
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

internal fun stripLeadingBom(text: String): String =
    if (text.isNotEmpty() && text[0] == '\uFEFF') text.substring(1) else text

internal fun isSafeLinkDestination(destination: String): Boolean {
    val trimmed = destination.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.startsWith("#")) return true
    val colon = trimmed.indexOf(':')
    if (colon < 0) {
        // Relative path without scheme, disallow protocol-relative "//evil" only? Relative paths are safe non-executing links.
        return !trimmed.startsWith("//")
    }
    // Check if scheme precedes any path/query delimiter
    val slash = trimmed.indexOf('/')
    val query = trimmed.indexOf('?')
    val hash = trimmed.indexOf('#')
    val firstDelimiter = listOf(slash, query, hash).filter { it >= 0 }.minOrNull() ?: Int.MAX_VALUE
    if (colon > firstDelimiter) return true
    val scheme = trimmed.substring(0, colon).lowercase()
    return scheme == "http" || scheme == "https" || scheme == "mailto"
}
