package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The in-flight list is the only thing standing between a crash and thirty megabytes that no
 * row points at, so these tests are about the two ways it can fail: a write cut short and a
 * read that gives up on the whole file because of one bad row.
 */
class ActiveStoreTest {

    private fun tempFile(): File {
        val file = File.createTempFile("active-downloads", ".json")
        file.delete()
        return file
    }

    private fun row(id: String, done: Long = 1024L, kind: ActiveRow.Kind = ActiveRow.Kind.HLS) =
        ActiveRow(
            id = id,
            url = "https://cdn.example.com/film/index.m3u8",
            name = "film.mp4",
            dir = "/data/downloads",
            kind = kind,
            doneBytes = done,
            totalBytes = 40L * 1024 * 1024,
            headers = mapOf("Referer" to "https://example.com/"),
            updatedAt = 1_700_000_000_000L,
        )

    @Test
    fun everyRowComesBackAsItWentIn() {
        val store = ActiveStore(tempFile())
        store.save(listOf(row("hls-1"), row("hls-2", kind = ActiveRow.Kind.ARIA2)))

        val loaded = store.load()

        assertEquals(2, loaded.size)
        val first = loaded.first { it.id == "hls-1" }
        assertEquals("film.mp4", first.name)
        assertEquals(ActiveRow.Kind.HLS, first.kind)
        assertEquals(1024L, first.doneBytes)
        assertEquals(40L * 1024 * 1024, first.totalBytes)
        assertEquals("https://example.com/", first.headers["Referer"])
        assertEquals(ActiveRow.Kind.ARIA2, loaded.first { it.id == "hls-2" }.kind)
    }

    /**
     * The crash case: the process died while the new list was being written. The rename never
     * happened, so the old list is still the file, and it has to read back whole.
     */
    @Test
    fun aWriteCutShortLeavesTheOldListReadable() {
        val file = tempFile()
        val store = ActiveStore(file)
        store.save(listOf(row("hls-1", done = 2048L)))

        // Exactly what a process killed mid-write leaves behind: a temp file with half the
        // new list in it, and the real file untouched.
        File(file.parentFile, file.name + ".tmp").writeText("""[{"id":"hls-9","na""")

        val loaded = store.load()

        assertEquals(1, loaded.size)
        assertEquals("hls-1", loaded[0].id)
        assertEquals(2048L, loaded[0].doneBytes)
    }

    /** A file that really was truncated still holds whole rows: take those. */
    @Test
    fun aTruncatedFileStillGivesBackItsWholeRows() {
        val file = tempFile()
        ActiveStore(file).save(listOf(row("hls-1"), row("hls-2"), row("hls-3")))
        val text = file.readText()
        // Cut it inside the third row, the way a kill during a plain write would.
        val cut = text.indexOf("hls-3")
        file.writeText(text.substring(0, cut + 3))

        val loaded = ActiveStore(file).load()

        assertEquals(2, loaded.size)
        assertEquals(listOf("hls-1", "hls-2"), loaded.map { it.id })
    }

    @Test
    fun savingLeavesNoTempFileBehind() {
        val file = tempFile()
        val store = ActiveStore(file)
        store.save(listOf(row("hls-1")))

        assertTrue(file.exists())
        assertFalse(File(file.parentFile, file.name + ".tmp").exists())
    }

    @Test
    fun aMissingFileIsAnEmptyListNotACrash() {
        val store = ActiveStore(File(System.getProperty("java.io.tmpdir"), "never-written-eldeeb.json"))
        assertTrue(store.load().isEmpty())
    }

    /** A row without an id cannot be resumed or removed, so it is not a row. */
    @Test
    fun aRowWithNoIdIsDroppedAndTheRestSurvives() {
        val file = tempFile()
        file.writeText("""[{"name":"nameless"},{"id":"hls-1","name":"film.mp4","done":5}]""")

        val loaded = ActiveStore(file).load()

        assertEquals(1, loaded.size)
        assertEquals("hls-1", loaded[0].id)
        assertEquals(5L, loaded[0].doneBytes)
    }
}
