package com.mca.csdepartment.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentFormatHelperTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `extractGoogleDriveFileId handles file and docs URLs`() {
        assertEquals(
            "1ZK9H2ukOhSM9z1qRjev6GqTL6rmdsgzm",
            DocumentFormatHelper.extractGoogleDriveFileId(
                "https://docs.google.com/document/d/1ZK9H2ukOhSM9z1qRjev6GqTL6rmdsgzm/edit?usp=drivesdk"
            )
        )
        assertEquals(
            "10rgWZJrcnY0ec8oQyGMaMFQEv_TsQj7V",
            DocumentFormatHelper.extractGoogleDriveFileId(
                "https://drive.google.com/file/d/10rgWZJrcnY0ec8oQyGMaMFQEv_TsQj7V/view?usp=drive_link"
            )
        )
        assertEquals(
            DocumentFormatHelper.DriveUrlKind.GOOGLE_DOC,
            DocumentFormatHelper.parseDriveUrl("https://docs.google.com/document/d/abc123/edit").kind
        )
        assertEquals(
            DocumentFormatHelper.DriveUrlKind.GOOGLE_SHEET,
            DocumentFormatHelper.parseDriveUrl("https://docs.google.com/spreadsheets/d/abc123/edit").kind
        )
        assertEquals(
            DocumentFormatHelper.DriveUrlKind.GOOGLE_SLIDE,
            DocumentFormatHelper.parseDriveUrl("https://docs.google.com/presentation/d/abc123/edit").kind
        )
    }

    @Test
    fun `buildDownloadFileName preserves docx pdf and image formats without double extension`() {
        assertEquals(
            "Word File.docx",
            DocumentFormatHelper.buildDownloadFileName(
                title = "Word File",
                rawUrl = "https://docs.google.com/document/d/1ZK9H2ukOhSM9z1qRjev6GqTL6rmdsgzm/edit",
                resolvedExt = ".docx",
                serverFileName = "Programs_Complete.docx"
            )
        )
        assertEquals(
            "Programs.docx",
            DocumentFormatHelper.buildDownloadFileName(
                title = "Programs.docx",
                rawUrl = "https://example.com/Programs.docx",
                resolvedExt = ".docx"
            )
        )
        assertEquals(
            "Network Programming.pdf",
            DocumentFormatHelper.buildDownloadFileName(
                title = "Network Programming",
                rawUrl = "https://drive.google.com/file/d/10rgWZJrcnY0ec8oQyGMaMFQEv_TsQj7V/view",
                resolvedExt = ".pdf"
            )
        )
        assertEquals(
            "Unit 1.2.docx",
            DocumentFormatHelper.buildDownloadFileName(
                title = "Unit 1.2",
                rawUrl = "https://example.com/file",
                resolvedExt = ".docx"
            )
        )
    }

    @Test
    fun `parseContentDispositionFileName decodes quoted and RFC5987 filenames`() {
        assertEquals(
            "Programs_Complete.docx",
            DocumentFormatHelper.parseContentDispositionFileName(
                "attachment; filename=\"Programs_Complete.docx\""
            )
        )
        assertEquals(
            "Data Mining.docx",
            DocumentFormatHelper.parseContentDispositionFileName(
                "attachment; filename=\"DataMining.docx\"; filename*=UTF-8''Data%20Mining.docx"
            )
        )
    }

    @Test
    fun `inspectLocalFile detects docx with windows backslash zip entries`() {
        val docxFile = tempFolder.newFile("sample.dat")
        ZipOutputStream(FileOutputStream(docxFile)).use { zos ->
            zos.putNextEntry(ZipEntry("word\\document.xml"))
            zos.write("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body/></w:document>".toByteArray())
            zos.closeEntry()
        }

        val detected = DocumentFormatHelper.inspectLocalFile(
            file = docxFile,
            rawUrl = "https://drive.google.com/file/d/someId/view",
            serverFileName = null,
            contentType = "application/octet-stream"
        )
        assertEquals(".docx", detected.extension)
        assertEquals(DocumentFormatHelper.FileCategory.DOCX, detected.category)
    }

    @Test
    fun `inspectLocalFile detects pdf jpg png xlsx pptx and plain text`() {
        val pdf = tempFolder.newFile("a.dat").apply { writeBytes("%PDF-1.5\n...".toByteArray()) }
        assertEquals(DocumentFormatHelper.FileCategory.PDF, DocumentFormatHelper.inspectLocalFile(pdf).category)

        val jpg = tempFolder.newFile("b.dat").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())) }
        assertEquals(".jpg", DocumentFormatHelper.inspectLocalFile(jpg).extension)

        val png = tempFolder.newFile("c.dat").apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) }
        assertEquals(".png", DocumentFormatHelper.inspectLocalFile(png).extension)

        val xlsx = tempFolder.newFile("d.dat")
        ZipOutputStream(FileOutputStream(xlsx)).use { zos ->
            zos.putNextEntry(ZipEntry("xl/workbook.xml"))
            zos.write("<workbook/>".toByteArray())
            zos.closeEntry()
        }
        assertEquals(".xlsx", DocumentFormatHelper.inspectLocalFile(xlsx).extension)

        val pptx = tempFolder.newFile("e.dat")
        ZipOutputStream(FileOutputStream(pptx)).use { zos ->
            zos.putNextEntry(ZipEntry("ppt/presentation.xml"))
            zos.write("<presentation/>".toByteArray())
            zos.closeEntry()
        }
        assertEquals(".pptx", DocumentFormatHelper.inspectLocalFile(pptx).extension)

        val txt = tempFolder.newFile("f.dat").apply { writeText("Hello World", StandardCharsets.UTF_8) }
        assertEquals(DocumentFormatHelper.FileCategory.TEXT_CODE, DocumentFormatHelper.inspectLocalFile(txt).category)
    }

    @Test
    fun `isEligibleForExternalDownload allows only notes and practical files`() {
        assertTrue(ExternalDownloadHelper.isEligibleForExternalDownload("practical_network_programming"))
        assertTrue(ExternalDownloadHelper.isEligibleForExternalDownload("practical_files"))
        assertTrue(ExternalDownloadHelper.isEligibleForExternalDownload("bridge_course"))
        assertTrue(ExternalDownloadHelper.isEligibleForExternalDownload("note_ai_computational_intelligence"))
        assertTrue(ExternalDownloadHelper.isEligibleForExternalDownload("notebridge_visual_basic"))
        assertTrue(ExternalDownloadHelper.isEligibleForExternalDownload("lecture_notes"))

        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload("pyq_network_programming"))
        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload("pyqbridge_visual_basic"))
        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload("assignment_oops_java"))
        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload("sessional_data_mining_analytics"))
        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload("syllabus"))
        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload("project"))
        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload(""))
        assertFalse(ExternalDownloadHelper.isEligibleForExternalDownload(null))
    }

    @Test
    fun `isDriveHtmlInterstitial detects Drive HTML error pages without blocking real html URLs`() {
        val htmlBytes = "<!DOCTYPE html><html><body>Google Drive warning</body></html>".toByteArray()
        assertTrue(
            DocumentFormatHelper.isDriveHtmlInterstitial(
                bytes = htmlBytes,
                contentType = "text/html; charset=utf-8",
                rawUrl = "https://docs.google.com/document/d/abc123/edit",
                serverFileName = null
            )
        )
        assertFalse(
            DocumentFormatHelper.isDriveHtmlInterstitial(
                bytes = htmlBytes,
                contentType = "text/html",
                rawUrl = "https://example.com/syllabus.html",
                serverFileName = "syllabus.html"
            )
        )
    }
}
