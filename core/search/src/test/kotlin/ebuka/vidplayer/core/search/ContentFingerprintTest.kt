package ebuka.vidplayer.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ContentFingerprintTest {
    @Test
    fun identicalFilesInDifferentFoldersProduceSamePartialSha256() {
        val root = Files.createTempDirectory("vidplayer_fp_").toFile()
        try {
            val dirA = File(root, "sourceA").apply { mkdirs() }
            val dirB = File(root, "sourceB/sub").apply { mkdirs() }
            val fileA = File(dirA, "clip.mp4")
            val fileB = File(dirB, "renamed_copy.mp4")
            val fileC = File(dirB, "different_middle.mp4")

            val payload = ByteArray(256 * 1024) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
            fileA.writeBytes(payload)
            fileB.writeBytes(payload)

            val modified = payload.copyOf()
            modified[payload.size / 2] = (modified[payload.size / 2].toInt() xor 0xFF).toByte()
            fileC.writeBytes(modified)

            val hashA = DuplicateFinderEngine.partialSha256(fileA)
            val hashB = DuplicateFinderEngine.partialSha256(fileB)
            val hashC = DuplicateFinderEngine.partialSha256(fileC)

            assertNotNull(hashA)
            assertEquals(hashA, hashB)
            assertNotEquals(hashA, hashC)
        } finally {
            root.deleteRecursively()
        }
    }
}
