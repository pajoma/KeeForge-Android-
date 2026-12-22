package vault.kdbx

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Base64
import java.util.UUID
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2

/** The parts of the database XML the app reads. */
internal class XmlDatabase(
    val recycleBin: UUID?,
    val customIcons: Map<UUID, ByteArray>,
    val entries: List<XmlEntry>,
    val groups: List<XmlGroup>,
)

internal class XmlGroup {
    var id: UUID = UUID.randomUUID()
    var name = ""
    var notes = ""
    var iconId = 48
    var customIcon: UUID? = null
    var tags: List<String> = emptyList()
    /** Null inherits the parent's answer. */
    var searchable: Boolean? = null
    val times = XmlTimes()
    val entries = ArrayList<XmlEntry>()
    val groups = ArrayList<XmlGroup>()
}

internal class XmlEntry {
    var id: UUID = UUID.randomUUID()
    var iconId = 0
    var customIcon: UUID? = null
    var tags: List<String> = emptyList()
    val times = XmlTimes()
    val strings = ArrayList<XmlString>()
    val attachments = ArrayList<String>()
    val history = ArrayList<XmlEntry>()
}

internal class XmlTimes {
    var created: Instant? = null
    var modified: Instant? = null
    var moved: Instant? = null
    var expires = false
    var expiry: Instant? = null
    var previousParent: UUID? = null
}

internal class XmlString(val key: String, val value: String, val isProtected: Boolean)

/** Streams the payload XML into an [XmlDatabase], unmasking protected values as they pass. */
internal class DatabaseXml private constructor(private val innerStream: InnerStream) : DefaultHandler2() {
    private class Frame(val name: String, val target: Any?, val isProtected: Boolean) {
        val text = StringBuilder()
    }

    private object Document
    private object Meta
    private object Root
    private object CustomIcons
    private object History
    private class IconBuilder(var id: UUID? = null, var data: ByteArray? = null)
    private class StringBuilderTarget(var key: String = "", var value: String = "", var isProtected: Boolean = false)
    private class BinaryBuilder(var key: String = "")

    private val stack = ArrayList<Frame>()
    private var recycleBin: UUID? = null
    private val customIcons = HashMap<UUID, ByteArray>()
    private val entries = ArrayList<XmlEntry>()
    private val groups = ArrayList<XmlGroup>()

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
        val name = if (qName.isNullOrEmpty()) localName.orEmpty() else qName
        if (stack.size >= MAX_DEPTH) throw SAXException("Elements nest too deep")
        val target = if (stack.isEmpty()) {
            if (name != "KeePassFile") throw SAXException("Unexpected root element")
            Document
        } else {
            child(stack.last().target, name)
        }
        val isProtected = name == "Value" && attributes.getValue("Protected").equals("true", ignoreCase = true)
        stack.add(Frame(name, target, isProtected))
    }

    override fun characters(chars: CharArray, start: Int, length: Int) {
        stack.last().text.append(chars, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
        val frame = stack.removeAt(stack.lastIndex)
        // Every protected value moves the stream on, also those in elements the app ignores.
        val text = if (frame.isProtected) unmask(frame.text) else frame.text.toString()
        val parent = stack.lastOrNull() ?: return
        store(frame, text, parent.target)
    }

    /** A database never declares a DOCTYPE; refusing one rules out entity tricks. */
    override fun startDTD(name: String?, publicId: String?, systemId: String?): Unit = throw SAXException("DOCTYPE is not allowed")

    override fun resolveEntity(publicId: String?, systemId: String?): InputSource = throw SAXException("External entities are not allowed")

    private fun child(parent: Any?, name: String): Any? = when (parent) {
        Document -> when (name) {
            "Meta" -> Meta
            "Root" -> Root
            else -> null
        }
        Meta -> if (name == "CustomIcons") CustomIcons else null
        CustomIcons -> if (name == "Icon") IconBuilder() else null
        Root -> container(name)
        is XmlGroup -> if (name == "Times") parent.times else container(name)
        is XmlEntry -> when (name) {
            "Times" -> parent.times
            "String" -> StringBuilderTarget()
            "Binary" -> BinaryBuilder()
            "History" -> History
            else -> null
        }
        History -> if (name == "Entry") XmlEntry() else null
        else -> null
    }

    private fun container(name: String): Any? = when (name) {
        "Group" -> XmlGroup()
        "Entry" -> XmlEntry()
        else -> null
    }

    private fun store(frame: Frame, text: String, parent: Any?) {
        val name = frame.name
        val child = frame.target
        when (parent) {
            Meta -> if (name == "RecycleBinUUID") recycleBin = uuid(text)
            CustomIcons -> if (child is IconBuilder) child.id?.let { id -> child.data?.let { customIcons[id] = it } }
            is IconBuilder -> when (name) {
                "UUID" -> parent.id = uuid(text)
                "Data" -> parent.data = base64(text)
            }
            Root -> when (child) {
                is XmlGroup -> groups.add(child)
                is XmlEntry -> entries.add(child)
            }
            is XmlGroup -> when (child) {
                is XmlGroup -> parent.groups.add(child)
                is XmlEntry -> parent.entries.add(child)
                else -> when (name) {
                    "UUID" -> uuid(text)?.let { parent.id = it }
                    "Name" -> parent.name = text
                    "Notes" -> parent.notes = text
                    "IconID" -> parent.iconId = text.trim().toIntOrNull() ?: 0
                    "CustomIconUUID" -> parent.customIcon = uuid(text)
                    "Tags" -> parent.tags = tags(text)
                    "EnableSearching" -> parent.searchable = text.trim().lowercase().toBooleanStrictOrNull()
                    "PreviousParentGroup" -> parent.times.previousParent = uuid(text)
                }
            }
            is XmlEntry -> when (child) {
                is StringBuilderTarget -> if (child.key.isNotEmpty()) {
                    parent.strings.add(XmlString(child.key, child.value, child.isProtected))
                }
                is BinaryBuilder -> parent.attachments.add(child.key)
                else -> when (name) {
                    "UUID" -> uuid(text)?.let { parent.id = it }
                    "IconID" -> parent.iconId = text.trim().toIntOrNull() ?: 0
                    "CustomIconUUID" -> parent.customIcon = uuid(text)
                    "Tags" -> parent.tags = tags(text)
                    "PreviousParentGroup" -> parent.times.previousParent = uuid(text)
                }
            }
            History -> if (child is XmlEntry) (stack[stack.lastIndex - 1].target as? XmlEntry)?.history?.add(child)
            is XmlTimes -> when (name) {
                "CreationTime" -> parent.created = instant(text)
                "LastModificationTime" -> parent.modified = instant(text)
                "LocationChanged" -> parent.moved = instant(text)
                "Expires" -> parent.expires = text.trim().equals("true", ignoreCase = true)
                "ExpiryTime" -> parent.expiry = instant(text)
            }
            is StringBuilderTarget -> when (name) {
                "Key" -> parent.key = text
                "Value" -> {
                    parent.value = text
                    parent.isProtected = frame.isProtected
                }
            }
            is BinaryBuilder -> if (name == "Key") parent.key = text
        }
    }

    private fun unmask(text: CharSequence): String {
        val masked = base64(text.toString()) ?: throw SAXException("A protected value is not Base64")
        return String(innerStream.unmask(masked), Charsets.UTF_8)
    }

    companion object {
        private const val MAX_DEPTH = 256
        private val none = UUID(0, 0)

        /** Seconds from 0001-01-01, KDBX 4's epoch, to 1970-01-01. */
        private const val EPOCH_OFFSET = 62_135_596_800L

        fun read(payload: Payload): XmlDatabase {
            val handler = DatabaseXml(payload.innerStream)
            try {
                val reader = SAXParserFactory.newInstance().newSAXParser().xmlReader
                reader.contentHandler = handler
                reader.errorHandler = handler
                reader.entityResolver = handler
                reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
                reader.parse(InputSource(ByteArrayInputStream(payload.xml)))
            } catch (error: SAXException) {
                // The parser's own message can quote the document.
                throw KdbxException.Damaged("The database XML is not readable (${error.javaClass.simpleName})")
            }
            return XmlDatabase(handler.recycleBin, handler.customIcons, handler.entries, handler.groups)
        }

        private fun base64(text: String): ByteArray? = try {
            Base64.getMimeDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            null
        }

        private fun uuid(text: String): UUID? {
            val bytes = base64(text)?.takeIf { it.size == 16 } ?: return null
            val buffer = ByteBuffer.wrap(bytes)
            return UUID(buffer.long, buffer.long).takeIf { it != none }
        }

        private fun tags(text: String): List<String> = text.split(',', ';').map(String::trim).filter(String::isNotEmpty)

        /** KDBX 4's binary form, or the ISO 8601 text of KDBX 3.1 and some other writers. */
        private fun instant(text: String): Instant? {
            val trimmed = text.trim()
            return try {
                val binary = if (trimmed.length == 12) base64(trimmed)?.takeIf { it.size == 8 } else null
                if (binary != null) {
                    Instant.ofEpochSecond(ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN).long - EPOCH_OFFSET)
                } else {
                    OffsetDateTime.parse(trimmed).toInstant()
                }
            } catch (_: DateTimeException) {
                null
            }
        }
    }
}
