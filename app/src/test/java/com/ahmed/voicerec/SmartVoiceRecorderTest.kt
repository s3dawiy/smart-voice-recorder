package com.ahmed.voicerec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SmartVoiceRecorderTest {

    @Test
    fun `createUniqueSegmentFiles prevents name collisions for rapid REC and CALL segments`() {
        val tempDir = createTempDirectory("voicerec_test").toFile()
        try {
            val (part1, final1) = RecorderService.createUniqueSegmentFiles(tempDir, "REC")
            // Simulate first file existing as .part
            part1.writeBytes(ByteArray(2048))

            val (part2, final2) = RecorderService.createUniqueSegmentFiles(tempDir, "REC")
            assertNotEquals("Second segment must have a unique filename", final1.name, final2.name)
            assertTrue(part2.name.endsWith(".mp3.part"))
            assertTrue(final2.name.endsWith(".mp3"))

            // Simulate completed .mp3 file existing
            final2.writeBytes(ByteArray(2048))
            val (_, final3) = RecorderService.createUniqueSegmentFiles(tempDir, "REC")
            assertNotEquals(final1.name, final3.name)
            assertNotEquals(final2.name, final3.name)

            // Verify CALL prefix distinction
            val (callPart, callFinal) = RecorderService.createUniqueSegmentFiles(tempDir, "CALL")
            assertTrue(callPart.name.startsWith("CALL_"))
            assertTrue(callFinal.name.startsWith("CALL_"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `RecorderState notifyFilesChanged increments filesVersion reactively`() {
        val initial = RecorderState.filesVersion.value
        RecorderState.notifyFilesChanged()
        assertEquals(initial + 1, RecorderState.filesVersion.value)
    }

    @Test
    fun `small incomplete part files are distinguishable from valid mp3 files`() {
        val tempDir = createTempDirectory("voicerec_filter_test").toFile()
        try {
            val activePart = File(tempDir, "REC_20261103_120000.mp3.part").apply {
                writeBytes(ByteArray(4096))
            }
            val completedMp3 = File(tempDir, "REC_20261103_115000.mp3").apply {
                writeBytes(ByteArray(8192))
            }

            val visibleCompletedFiles = tempDir.listFiles { f ->
                f.isFile && f.extension.equals("mp3", ignoreCase = true) && !f.name.endsWith(".part") && f.length() > 0L
            }.orEmpty()

            assertEquals(1, visibleCompletedFiles.size)
            assertEquals(completedMp3.name, visibleCompletedFiles.first().name)
            assertFalse(visibleCompletedFiles.any { it.name == activePart.name })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `RecorderState call and notification flags transition cleanly`() {
        RecorderState.inCall.value = true
        RecorderState.callPaused.value = true
        RecorderState.notificationsBlocked.value = true
        assertTrue(RecorderState.inCall.value)
        assertTrue(RecorderState.callPaused.value)
        assertTrue(RecorderState.notificationsBlocked.value)

        RecorderState.inCall.value = false
        RecorderState.callPaused.value = false
        RecorderState.notificationsBlocked.value = false
        assertFalse(RecorderState.inCall.value)
        assertFalse(RecorderState.callPaused.value)
        assertFalse(RecorderState.notificationsBlocked.value)
    }
}
