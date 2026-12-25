package app.aaps.plugins.nativecgm.driver

import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.fail as failNow

/*
 * The checks of JUnit 4, with its order of the arguments, on top of kotlin.test. The tests that were taken from Glucy with
 * their code use them, so they stay as they are there.
 */

fun assertEquals(expected: Any?, actual: Any?) = kotlin.test.assertEquals(expected, actual)
fun assertEquals(message: String?, expected: Any?, actual: Any?) = kotlin.test.assertEquals(expected, actual, message)
fun assertEquals(expected: Double, actual: Double, delta: Double) = assertEquals(null, expected, actual, delta)
fun assertEquals(expected: Float, actual: Float, delta: Float) = assertEquals(null, expected, actual, delta)
fun assertEquals(message: String?, expected: Double, actual: Double, delta: Double) {
    if (expected.compareTo(actual) != 0 && !(abs(expected - actual) <= delta)) failNow("${message.orEmpty()} expected $expected but was $actual")
}

fun assertEquals(message: String?, expected: Float, actual: Float, delta: Float) {
    if (expected.compareTo(actual) != 0 && !(abs(expected - actual) <= delta)) failNow("${message.orEmpty()} expected $expected but was $actual")
}

fun assertNotEquals(unexpected: Any?, actual: Any?) = kotlin.test.assertNotEquals(unexpected, actual)
fun assertNotEquals(message: String?, unexpected: Any?, actual: Any?) = kotlin.test.assertNotEquals(unexpected, actual, message)
fun assertTrue(value: Boolean) = kotlin.test.assertTrue(value)
fun assertTrue(message: String?, value: Boolean) = kotlin.test.assertTrue(value, message)
fun assertFalse(value: Boolean) = kotlin.test.assertFalse(value)
fun assertFalse(message: String?, value: Boolean) = kotlin.test.assertFalse(value, message)
fun assertNull(value: Any?) = kotlin.test.assertNull(value)
fun assertNull(message: String?, value: Any?) = kotlin.test.assertNull(value, message)
fun assertNotNull(value: Any?) {
    kotlin.test.assertNotNull(value)
}

fun assertNotNull(message: String?, value: Any?) {
    kotlin.test.assertNotNull(value, message)
}

fun assertSame(expected: Any?, actual: Any?) = kotlin.test.assertSame(expected, actual)
fun assertNotSame(unexpected: Any?, actual: Any?) = kotlin.test.assertNotSame(unexpected, actual)
fun assertArrayEquals(expected: ByteArray?, actual: ByteArray?) = kotlin.test.assertContentEquals(expected, actual)
fun assertArrayEquals(message: String?, expected: ByteArray?, actual: ByteArray?) = kotlin.test.assertContentEquals(expected, actual, message)
fun assertArrayEquals(expected: IntArray?, actual: IntArray?) = kotlin.test.assertContentEquals(expected, actual)
fun assertArrayEquals(message: String?, expected: IntArray?, actual: IntArray?) = kotlin.test.assertContentEquals(expected, actual, message)
fun assertArrayEquals(expected: LongArray?, actual: LongArray?) = kotlin.test.assertContentEquals(expected, actual)
fun assertArrayEquals(expected: DoubleArray, actual: DoubleArray, delta: Double) = assertArrayEquals(null, expected, actual, delta)
fun assertArrayEquals(message: String?, expected: DoubleArray, actual: DoubleArray, delta: Double) {
    kotlin.test.assertEquals(expected.size, actual.size, message)
    for (i in expected.indices) assertEquals("${message.orEmpty()} at $i", expected[i], actual[i], delta)
}

fun assertArrayEquals(expected: FloatArray, actual: FloatArray, delta: Float) = assertArrayEquals(null, expected, actual, delta)
fun assertArrayEquals(message: String?, expected: FloatArray, actual: FloatArray, delta: Float) {
    kotlin.test.assertEquals(expected.size, actual.size, message)
    for (i in expected.indices) assertEquals("${message.orEmpty()} at $i", expected[i], actual[i], delta)
}

fun <T : Throwable> assertThrows(kind: Class<T>, action: () -> Any?): T {
    try {
        action()
    } catch (e: Throwable) {
        if (kind.isInstance(e)) return kind.cast(e)
        throw e
    }
    failNow("expected ${kind.name}")
}

fun <T : Throwable> assertThrows(message: String?, kind: Class<T>, action: () -> Any?): T = assertThrows(kind, action)

fun fail(message: String? = null): Nothing = failNow(message)

/** Folders for one test, which are gone when the tests are over. */
class TemporaryFolder {

    val root: File by lazy { Files.createTempDirectory("aaps").toFile().also { it.deleteOnExit() } }

    fun newFolder(name: String? = null): File =
        if (name != null) File(root, name).also { it.mkdirs() } else Files.createTempDirectory(root.toPath(), "folder").toFile()

    fun newFile(name: String? = null): File = if (name != null) File(root, name).also { it.createNewFile() } else File.createTempFile("file", null, root)
}
