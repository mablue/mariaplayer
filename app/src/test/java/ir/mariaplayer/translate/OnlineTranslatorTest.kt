package ir.mariaplayer.translate

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineTranslatorTest {

    @Test
    fun chunkLinesSplitsByCountAndCharLimit() {
        val lines = (1..60).map { "line $it" }
        val chunks = OnlineTranslator.chunkLines(lines, maxLines = 25, maxChars = 1200)
        assertEquals(3, chunks.size)
        assertEquals(25, chunks[0].size)
        assertEquals(25, chunks[1].size)
        assertEquals(10, chunks[2].size)
    }

    @Test
    fun chunkLinesRespectsCharBudgetAndOversizedSingleLine() {
        val lines = listOf("a".repeat(700), "b".repeat(700), "c".repeat(1500), "short")
        val chunks = OnlineTranslator.chunkLines(lines, maxLines = 25, maxChars = 1200)
        assertEquals(4, chunks.size)
        assertEquals(listOf("a".repeat(700)), chunks[0])
        assertEquals(listOf("b".repeat(700)), chunks[1])
        assertEquals(listOf("c".repeat(1500)), chunks[2])
        assertEquals(listOf("short"), chunks[3])
    }

    @Test
    fun cleanTranslatedLineFlattensNewlinesAndRejectsNullLiterals() {
        assertNull(OnlineTranslator.cleanTranslatedLine(null))
        assertNull(OnlineTranslator.cleanTranslatedLine("   "))
        assertNull(OnlineTranslator.cleanTranslatedLine("null"))
        assertNull(OnlineTranslator.cleanTranslatedLine("NULL"))
        assertEquals("سلام دنیا", OnlineTranslator.cleanTranslatedLine("  سلام\nدنیا\r\n "))
    }

    @Test
    fun translateBatchShortCircuitsEmptyAndBlankOnlyInputs() = runBlocking {
        assertEquals(emptyList<String>(), OnlineTranslator.translateBatch(emptyList(), "fa"))
        assertEquals(listOf("", "", ""), OnlineTranslator.translateBatch(listOf("", "  ", "\t"), "fa"))
        assertNull(OnlineTranslator.translateBatch(listOf("hello"), "   "))
    }
}
