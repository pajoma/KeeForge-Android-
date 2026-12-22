package vault

import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTest {
    @Test
    fun `protected values are not held in plain text while unlocked`() {
        val session = Fixtures.open("kitchen-sink.kdbx")
        assertTrue("the walker sees plain fields", "Router Admin" in readableText(session))
        assertFalse("TagRouterSecret1" in readableText(session))
        assertFalse("TotpSecret1" in readableText(session))
    }

    @Test
    fun `a lock leaves nothing readable`() {
        val session = Fixtures.open("kitchen-sink.kdbx")
        val id = session.allEntries().single { it.title == "Router Admin" }.id
        session.lock()
        val text = readableText(session)
        for (value in listOf("Router Admin", "tag-router-user", "TagRouterSecret1", "Tagged")) {
            assertFalse(value, value in text)
        }
        assertTrue(session.isLocked)
        assertThrows(DatabaseLockedException::class.java) { session.allEntries() }
        assertThrows(DatabaseLockedException::class.java) { session.reveal(id, FieldId.Password) }
    }

    @Test
    fun `locking twice is harmless`() {
        val session = Fixtures.open("test.kdbx")
        session.lock()
        session.lock()
        assertEquals(true, session.isLocked)
    }

    /** Every string and byte array reachable from [root] through this module's objects and collections. */
    private fun readableText(root: Any): String {
        val seen = IdentityHashMap<Any, Unit>()
        val text = StringBuilder()
        val queue = ArrayDeque<Any>().apply { add(root) }
        while (queue.isNotEmpty()) {
            val value = queue.removeFirst()
            if (seen.put(value, Unit) != null) continue
            when (value) {
                is String -> text.append(value).append('\n')
                is ByteArray -> text.append(String(value, Charsets.UTF_8)).append('\n')
                is CharArray -> text.append(String(value)).append('\n')
                is Map<*, *> -> value.forEach { (k, v) -> k?.let(queue::add); v?.let(queue::add) }
                is Iterable<*> -> value.forEach { it?.let(queue::add) }
                is Array<*> -> value.forEach { it?.let(queue::add) }
                else -> if (value.javaClass.name.startsWith("vault.")) {
                    generateSequence<Class<*>>(value.javaClass) { it.superclass }
                        .flatMap { it.declaredFields.asSequence() }
                        .filter { !Modifier.isStatic(it.modifiers) && !it.type.isPrimitive }
                        .forEach { field ->
                            if (field.declaringClass.name.startsWith("vault.")) {
                                field.isAccessible = true
                                field.get(value)?.let(queue::add)
                            }
                        }
                }
            }
        }
        return text.toString()
    }
}
