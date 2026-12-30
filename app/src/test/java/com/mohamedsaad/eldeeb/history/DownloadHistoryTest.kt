package com.mohamedsaad.eldeeb.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The history file is the only record of a download that is over, and the old version could
 * lose all of it to one crash: the write was a plain writeText, and a truncated file made the
 * read throw, which answered with an empty list, which the next download wrote back over the
 * file. These tests are that failure, and the recovery from it.
 */
class DownloadHistoryTest {

    private fun tempFile(): File {
        val file = File.createTempFile("download-history", ".json")
        file.delete()
        return file
    }

    private fun record(id: String, name: String = "film.mp4") = DownloadRecord(
        id = id,
        name = name,
        url = "https://example.com/" + name,
        dir = "/data/downloads",
        totalBytes = 1000L,
        doneBytes = 1000L,
        outcome = DownloadRecord.Outcome.COMPLETE,
        endedAt = 1_700_000_000_000L,
    )

    @Test
    fun aRecordSurvivesARestart() {
        val file = tempFile()
        DownloadHistory(file).add(record("a"))

        val reopened = DownloadHistory(file)
        reopened.load()

        assertEquals(1, reopened.records.value.size)
        assertEquals("film.mp4", reopened.records.value[0].name)
    }

    /** A crash during a write used to cost every row; now it costs the row being written. */
    @Test
    fun aTruncatedFileKeepsTheRowsItCanStillRead() {
        val file = tempFile()
        val history = DownloadHistory(file)
        history.add(record("a"))
        history.add(record("b"))
        history.add(record("c"))
        val text = file.readText()
        // Cut inside the oldest row, which is written last.
        file.writeText(text.substring(0, text.lastIndexOf("\"a\"") + 2))

        val reopened = DownloadHistory(file)
        reopened.load()

        assertEquals(listOf("c", "b"), reopened.records.value.map { it.id })
    }

    /** A file that parses as nothing at all is kept as a .broken copy, never overwritten blind. */
    @Test
    fun anUnreadableFileIsBackedUpBeforeItIsReplaced() {
        val file = tempFile()
        file.writeText("not json at all, just noise")

        val history = DownloadHistory(file)
        history.load()
        assertTrue(history.records.value.isEmpty())

        history.add(record("a"))

        val broken = File(file.parentFile, file.name + ".broken")
        assertTrue("the unreadable file is kept", broken.exists())
        assertEquals("not json at all, just noise", broken.readText())
        assertEquals(1, DownloadHistory(file).also { it.load() }.records.value.size)
    }

    @Test
    fun addingARecordDoesNotDuplicateAnEarlierOne() {
        val file = tempFile()
        val history = DownloadHistory(file)
        history.add(record("a"))
        history.add(record("a", name = "second.mp4"))

        assertEquals(1, history.records.value.size)
        assertEquals("second.mp4", history.records.value[0].name)
    }

    @Test
    fun theWriteIsAtomicSoNoHalfFileIsEverLeft() {
        val file = tempFile()
        val history = DownloadHistory(file)
        history.add(record("a"))
        history.add(record("b"))

        assertTrue(file.exists())
        assertTrue(!File(file.parentFile, file.name + ".tmp").exists())
        assertEquals(2, DownloadHistory(file).also { it.load() }.records.value.size)
    }

    @Test
    fun theExplanationOnAFinishedFileSurvivesARestart() {
        val file = tempFile()
        val first = DownloadHistory(file)
        first.load()
        first.add(
            record("gid-1").copy(
                name = "film.ts",
                note = "الصوت AC-3: اتحفظ TS عشان الصوت ميضيعش.",
            ),
        )
        // A second instance over the same file is what a restart looks like: the note used to
        // live on the row in memory and be gone here, leaving a .ts nobody could explain.
        val afterRestart = DownloadHistory(file)
        afterRestart.load()
        val row = afterRestart.records.value.firstOrNull { it.id == "gid-1" }
        assertTrue("the row is gone after a restart", row != null)
        assertEquals(
            "الصوت AC-3: اتحفظ TS عشان الصوت ميضيعش.",
            row?.note,
        )
    }

    @Test
    fun aRowWrittenBeforeTheNoteExistedStillLoads() {
        val file = tempFile()
        file.writeText(
            "[{\"id\":\"old-1\",\"name\":\"film.mp4\",\"url\":\"https://example.com/a\"," +
                "\"dir\":\"/d\",\"total\":10,\"done\":10,\"outcome\":\"COMPLETE\"," +
                "\"endedAt\":1700000000000,\"torrent\":false,\"reason\":\"\"," +
                "\"rawError\":\"\",\"httpStatus\":0}]",
        )
        val history = DownloadHistory(file)
        history.load()
        val row = history.records.value.firstOrNull { it.id == "old-1" }
        assertTrue("a row from before the field existed did not load", row != null)
        assertEquals(null, row?.note)
    }
}
