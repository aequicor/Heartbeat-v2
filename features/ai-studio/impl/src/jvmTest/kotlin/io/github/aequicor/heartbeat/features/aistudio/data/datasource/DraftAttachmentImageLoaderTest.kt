package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aistudio.api.StudioLocalProjectCatalog
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ImportChatAttachmentUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.display
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class DraftAttachmentImageLoaderTest {

    @Test
    fun loadsTheFullClipboardPngForADraftPendingAttachment() = runTest {
        val temporary = Files.createTempDirectory("heartbeat-draft-loader")
        try {
            val attachments = ChatAttachmentDataSourceImpl(temporary.toString(), Dispatchers.IO)
            val catalog = object : StudioLocalProjectCatalog {
                override suspend fun list(): Result<List<StudioLocalProjectCatalog.LocalProject>> = Result.success(emptyList())

                override suspend fun directoryFor(projectId: String): Result<String> =
                    Result.success(temporary.resolve(projectId).toString())
            }
            val png = stripedPng()
            val pasted = temporary.resolve("clipboard.png")
            Files.write(pasted, png)
            val draftId = "7d1ad2cc-0000-4000-8000-000000000001"
            val target = AttachmentCopyTarget(
                projectId = "00000000-0000-0000-0000-000000000000",
                scopeId = draftId, isDraft = true, generatedImage = true,
            )
            val imported = ImportChatAttachmentUseCaseImpl(attachments, catalog)(pasted.toUri().toASCIIString(), target)
                .getOrThrow().display()

            assertEquals("Изображение", imported.kind)
            assertTrue(imported.managedCopyPath != null)
            val thumbnail = assertIs<String>(imported.image?.thumbnail)
            assertTrue(Base64.decode(thumbnail).size < png.size)

            val loaded = DraftAttachmentImageLoaderImpl(attachments, Dispatchers.IO).load(imported).getOrThrow()
            assertTrue(png.contentEquals(Base64.decode(loaded.content)))
            assertEquals(thumbnail, loaded.image?.thumbnail)
        } finally {
            temporary.toFile().deleteRecursively()
        }
    }

    private fun stripedPng(): ByteArray {
        val image = BufferedImage(640, 143, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until 640) {
            val color = if (x % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            for (y in 0 until 143) image.setRGB(x, y, color)
        }
        ByteArrayOutputStream().use {
            check(ImageIO.write(image, "png", it))
            return it.toByteArray()
        }
    }
}
