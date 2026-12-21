package me.avinas.tempo.data.desktop

import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ExtensionPlaysJsonParserPropertyTest {
    private val now = 1_700_000_000_000L
    private val floor = 946_684_800_000L
    private val futureLimit = now + 7L * 24 * 60 * 60 * 1000

    private data class Result(
        val summary: ExtensionPlaysJsonParser.Summary,
        val records: List<ExtensionPlaysJsonParser.Record>
    )

    private fun parse(json: String, maxRecords: Int = 1000): Result = runBlocking {
        val records = mutableListOf<ExtensionPlaysJsonParser.Record>()
        val summary = ExtensionPlaysJsonParser(maxRecords, { now }).parse(json.byteInputStream()) {
            records.add(it)
        }
        Result(summary, records)
    }

    private fun row(title: String = "Good", timestamp: String = "1699000000000"): String =
        """{"title":"$title","artist":"Artist","timestampUtc":$timestamp}"""

    @Test
    fun `timestamp boundaries accept seconds and milliseconds only within the allowed window`() {
        val cases = listOf(
            "-1" to null, "0" to null,
            "946684799" to null, "946684800" to floor,
            "946684799999" to null, "946684800000" to floor,
            "99999999999" to null, "100000000000" to null,
            futureLimit.toString() to futureLimit, (futureLimit + 1).toString() to null,
            "\"NaN\"" to null, "\"Infinity\"" to null, "{}" to null,
            "\"1699000000\"" to 1_699_000_000_000L
        )
        for ((input, expected) in cases) {
            val result = parse("[${row(timestamp = input)}]")
            assertEquals("timestamp $input", if (expected == null) 0 else 1, result.summary.parsed)
            assertEquals(
                "timestamp $input",
                if (expected ==
                    null
                ) {
                    1
                } else {
                    0
                },
                result.summary.malformed
            )
            assertEquals(
                "timestamp $input",
                listOfNotNull(expected),
                result.records.map {
                    it.timestampUtc
                }
            )
            assertFalse(result.summary.truncated)
        }
    }

    @Test
    fun `seeded mixed rows preserve valid order and count every malformed element`() {
        val random = Random(0x54454d50)
        val invalid = listOf(
            "null", "true", "42", "\"text\"", "[]", "{}",
            """{"title":" ","artist":"Artist","timestampUtc":1699000000000}""",
            """{"title":"Bad","artist":[],"timestampUtc":1699000000000}""",
            """{"title":"Bad","artist":"Artist","timestampUtc":null}"""
        )
        repeat(40) { iteration ->
            val expected = mutableListOf<String>()
            var malformed = 0
            val rows = (0 until 50).map { index ->
                if (random.nextBoolean()) {
                    val title = "play-$iteration-$index"
                    expected.add(title)
                    row(title)
                } else {
                    malformed++
                    invalid[random.nextInt(invalid.size)]
                }
            }
            val array = rows.joinToString(",", "[", "]")
            val document = if (iteration % 2 ==
                0
            ) {
                array
            } else {
                """{"metadata":{"ignored":[1,2]},"HiStOrY":$array}"""
            }
            val result = parse(document)
            assertEquals("iteration $iteration", expected, result.records.map { it.title })
            assertEquals("iteration $iteration", expected.size, result.summary.parsed)
            assertEquals("iteration $iteration", malformed, result.summary.malformed)
            assertFalse(result.summary.truncated)
            assertEquals("repeat iteration $iteration", result, parse(document))
        }
    }

    @Test
    fun `seeded numeric values are clamped independently and text is bounded`() {
        val random = Random(123456)
        val values = listOf(
            -1L, 0L, 1L, 99L, 100L, 101L, 999_999L, 1_000_000L,
            1_000_001L, 86_399_999L, 86_400_000L, 86_400_001L
        ) +
            List(80) { random.nextLong(-10_000_000L, 100_000_000L) }
        val title = "x".repeat(501)
        val rows = values.map { value ->
            """{"title":"$title","artist":" Artist ","timestampUtc":1699000000000,"durationMs":$value,"listenedMs":$value,"totalPauseDurationMs":$value,"replayCount":$value,"pauseCount":$value,"seekCount":$value,"positionUpdatesCount":$value,"completionPercentage":$value}"""
        }
        val result = parse(rows.joinToString(",", "[", "]"))
        assertEquals(values.size, result.summary.parsed)
        assertEquals(0, result.summary.malformed)
        values.zip(result.records).forEach { (value, record) ->
            assertEquals("x".repeat(500), record.title)
            assertEquals("Artist", record.artist)
            assertEquals(value.coerceIn(0L, 86_400_000L), record.durationMs)
            assertEquals(value.coerceIn(0L, 86_400_000L), record.listenedMs)
            assertEquals(value.coerceIn(0L, 86_400_000L), record.totalPauseDurationMs)
            assertEquals(value.toInt().coerceIn(0, 1_000_000), record.replayCount)
            assertEquals(record.replayCount, record.pauseCount)
            assertEquals(record.replayCount, record.seekCount)
            assertEquals(record.replayCount, record.positionUpdatesCount)
            assertEquals(value.toInt().coerceIn(0, 100), record.completionPercentage)
        }
    }

    @Test
    fun `record cap counts valid records not malformed rows for arrays and wrappers`() {
        for (cap in 1..8) {
            val rows = (0 until 10).flatMap { listOf("null", row("play-$it")) }
            val array = rows.joinToString(",", "[", "]")
            for (document in listOf(array, """{"plays":$array}""")) {
                val result = parse(document, cap)
                assertEquals((0 until cap).map { "play-$it" }, result.records.map { it.title })
                assertEquals(cap, result.summary.parsed)
                assertEquals(cap, result.summary.malformed)
                assertTrue(result.summary.truncated)
            }
        }
    }

    @Test
    fun `cancellation stops before buffered malformed rows and later plays`() = runBlocking {
        val rows = listOf(row("first"), "null", row("second")).joinToString(",", "[", "]")
        val delivered = mutableListOf<String>()
        val import = launch {
            ExtensionPlaysJsonParser(nowMillis = { now }).parse(rows.byteInputStream()) { record ->
                delivered += record.title
                currentCoroutineContext().cancel()
            }
        }

        import.join()
        assertEquals(listOf("first"), delivered)
    }

    @Test
    fun `capacity boundary reports truncation only when rows remain`() {
        val cap = 3
        for (size in 0..4) {
            val document = (0 until size).joinToString(",", "[", "]") { row("play-$it") }
            val result = parse(document, cap)
            assertEquals(minOf(size, cap), result.summary.parsed)
            assertEquals(
                (0 until minOf(size, cap)).map {
                    "play-$it"
                },
                result.records.map { it.title }
            )
            assertEquals(size > cap, result.summary.truncated)
        }
    }

    @Test
    fun `second recognized array can exceed an already full first array`() {
        val first = row("first")
        val second = row("second")
        val exact = parse("""{"plays":[$first],"items":[],"meta":true}""", 1)
        val overflow = parse("""{"plays":[$first],"items":[$second]}""", 1)

        assertFalse(exact.summary.truncated)
        assertTrue(overflow.summary.truncated)
        assertEquals(exact.records, overflow.records)
    }

    @Test
    fun `truncated JSON fails after delivering only the complete prefix`() {
        val valid = row("prefix")
        for (suffix in listOf(",", ",{", ",\"unfinished", ", {\"title\":\"unfinished\"")) {
            val records = mutableListOf<ExtensionPlaysJsonParser.Record>()
            try {
                runBlocking {
                    ExtensionPlaysJsonParser(nowMillis = {
                        now
                    }).parse("[$valid$suffix".byteInputStream()) {
                        records.add(it)
                    }
                }
                fail("Expected malformed JSON to fail for suffix $suffix")
            } catch (expected: IOException) {
                assertEquals(listOf("prefix"), records.map { it.title })
            }
        }
    }
}
