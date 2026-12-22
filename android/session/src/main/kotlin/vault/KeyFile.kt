package vault

import java.io.ByteArrayInputStream
import java.util.Base64
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2
import vault.kdbx.hex
import vault.kdbx.sha256

class InvalidKeyFileException(message: String) : Exception(message)

/** Reads the 32-byte key out of any key file KeePass accepts. */
internal object KeyFile {
    fun key(file: ByteArray): ByteArray {
        if (file.isEmpty()) throw InvalidKeyFileException("The key file is empty")
        if (file.size == 32) return file.copyOf()
        val text = String(file, Charsets.ISO_8859_1)
        if (file.size == 64 && isHex(text)) return hex(text)
        // A file that claims to be a KeePass key file must be a sound one; anything else is hashed whole.
        return xmlKey(file) ?: sha256(file)
    }

    private fun isHex(text: String) = text.length % 2 == 0 && text.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private fun xmlKey(file: ByteArray): ByteArray? {
        val document = Document()
        try {
            SAXParserFactory.newInstance().newSAXParser().xmlReader.run {
                contentHandler = document
                errorHandler = document
                entityResolver = document
                setProperty("http://xml.org/sax/properties/lexical-handler", document)
                parse(InputSource(ByteArrayInputStream(file)))
            }
        } catch (_: SAXException) {
            if (document.isKeyFile) throw InvalidKeyFileException("The key file's XML is damaged")
            return null
        } catch (_: java.io.IOException) {
            return null
        }
        if (!document.isKeyFile) return null
        val data = document.data.filterNot(Char::isWhitespace)
        val key = when (document.version.trim().substringBefore('.')) {
            "1" -> runCatching { Base64.getDecoder().decode(data) }.getOrNull()
            "2" -> data.takeIf(::isHex)?.let(::hex)?.takeIf { bytes ->
                val check = document.check?.trim()
                check == null || check.equals(sha256(bytes).take(4).joinToString("") { "%02x".format(it) }, ignoreCase = true)
            }
            else -> throw InvalidKeyFileException("Unknown key file version")
        }
        return key?.takeIf { it.size == 32 } ?: throw InvalidKeyFileException("The key file's key is damaged")
    }

    private class Document : DefaultHandler2() {
        private val path = ArrayList<String>()
        private val collected = StringBuilder()
        private val versionText = StringBuilder()
        var isKeyFile = false
        var check: String? = null
        val data: String get() = collected.toString()
        val version: String get() = versionText.toString()

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            path.add(if (qName.isNullOrEmpty()) localName.orEmpty() else qName)
            if (path == listOf("KeyFile")) isKeyFile = true
            if (path == DATA) check = attributes.getValue("Hash")
        }

        override fun characters(chars: CharArray, start: Int, length: Int) {
            if (path == DATA) collected.append(chars, start, length)
            if (path == VERSION) versionText.append(chars, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            path.removeAt(path.lastIndex)
        }

        override fun startDTD(name: String?, publicId: String?, systemId: String?): Unit = throw SAXException("DOCTYPE is not allowed")

        // The default handler prints fatal errors in some parsers.
        override fun fatalError(error: org.xml.sax.SAXParseException): Unit = throw error

        private companion object {
            val DATA = listOf("KeyFile", "Key", "Data")
            val VERSION = listOf("KeyFile", "Meta", "Version")
        }
    }
}
