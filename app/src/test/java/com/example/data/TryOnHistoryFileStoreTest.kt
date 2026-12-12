package com.example.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Rule

class TryOnHistoryFileStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun resolvesOnlyFilesOwnedByTheHistoryDirectory() {
        val historyDirectory = File(temporaryFolder.root, "tryon_history")
        val result = File(historyDirectory, "tryon_test.jpg")
        assertEquals(result.canonicalFile, TryOnHistoryFileStore(historyDirectory).resolveResultFile(result.toURI().toString()))
    }

    @Test
    fun rejectsFilesOutsideTheHistoryDirectory() {
        val historyDirectory = File(temporaryFolder.root, "tryon_history")
        val external = File(temporaryFolder.root, "other.jpg")
        assertNull(TryOnHistoryFileStore(historyDirectory).resolveResultFile(external.toURI().toString()))
    }

    @Test
    fun deletesOnlyItsOwnStoredResultFiles() {
        val store = TryOnHistoryFileStore(File(temporaryFolder.root, "tryon_history"))
        val result = store.createResultFile()
        result.writeText("test-result")

        assertTrue(store.deleteResultFile(result.toURI().toString()))
        assertFalse(result.exists())
    }

    @Test
    fun deleteAllRemovesOnlyFilesOwnedByTheHistoryDirectory() {
        val historyDirectory = File(temporaryFolder.root, "tryon_history")
        val store = TryOnHistoryFileStore(historyDirectory)
        val first = store.createResultFile().apply { writeText("one") }
        val second = store.createResultFile().apply { writeText("two") }
        val external = File(temporaryFolder.root, "keep.jpg").apply { writeText("external") }

        assertEquals(2, store.deleteAll())
        assertFalse(first.exists())
        assertFalse(second.exists())
        assertTrue(external.exists())
    }

    @Test
    fun rejectsTraversalAndNonFileUris() {
        val historyDirectory = File(temporaryFolder.root, "tryon_history")
        val store = TryOnHistoryFileStore(historyDirectory)
        val traversal = File(historyDirectory, "../other.jpg").toURI().toString()
        assertNull(store.resolveResultFile(traversal))
        assertNull(store.resolveResultFile("content://media/external/images/1"))
    }
}
