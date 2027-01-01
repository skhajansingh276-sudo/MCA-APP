package com.mca.csdepartment.utils

import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfficeDocumentRendererTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `renderToHtml converts docx with backslash entries tables and media images`() {
        val docx = tempFolder.newFile("test.docx")
        val mediaOut = tempFolder.newFolder("media")

        val relsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId5" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/>
            </Relationships>
        """.trimIndent()

        val docXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                        xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                        xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>Practical Lab 1</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>Bold Output</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r>
                    <w:drawing>
                      <a:blip r:embed="rId5"/>
                    </w:drawing>
                  </w:r>
                </w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>Program</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Status</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(docx)).use { zos ->
            zos.putNextEntry(ZipEntry("word\\document.xml"))
            zos.write(docXml.toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word\\_rels\\document.xml.rels"))
            zos.write(relsXml.toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word\\media\\image1.png"))
            zos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            zos.closeEntry()
        }

        val rendered = OfficeDocumentRenderer.renderToHtml(
            file = docx,
            format = DocumentFormatHelper.formatForExtension("docx"),
            mediaCacheDir = mediaOut
        )

        assertTrue(rendered.html.contains("<h1>"))
        assertTrue(rendered.html.contains("Practical Lab 1"))
        assertTrue(rendered.html.contains("<strong>Bold Output</strong>"))
        assertTrue(rendered.html.contains("<table>"))
        assertTrue(rendered.html.contains("Program"))
        assertTrue(rendered.html.contains("<img src=\"image1.png\""))
        assertTrue(mediaOut.listFiles()?.any { it.name == "image1.png" && it.length() > 0 } == true)
    }

    @Test
    fun `renderToHtml converts xlsx pptx csv and txt files`() {
        val xlsx = tempFolder.newFile("sheet.xlsx")
        ZipOutputStream(FileOutputStream(xlsx)).use { zos ->
            zos.putNextEntry(ZipEntry("xl/workbook.xml"))
            zos.write("<workbook><sheets><sheet name=\"Marks\"/></sheets></workbook>".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write("<sst><si><t>Student</t></si><si><t>Score</t></si></sst>".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write("<worksheet><sheetData><row><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c></row><row><c r=\"A2\"><v>95</v></c></row></sheetData></worksheet>".toByteArray())
            zos.closeEntry()
        }
        val xlsxHtml = OfficeDocumentRenderer.renderToHtml(
            xlsx,
            DocumentFormatHelper.formatForExtension("xlsx"),
            tempFolder.newFolder("xlsx_media")
        ).html
        assertTrue(xlsxHtml.contains("Marks"))
        assertTrue(xlsxHtml.contains("Student"))
        assertTrue(xlsxHtml.contains("95"))

        val pptx = tempFolder.newFile("deck.pptx")
        ZipOutputStream(FileOutputStream(pptx)).use { zos ->
            zos.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
            zos.write("<p:sld xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"><p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Welcome Slide</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>".toByteArray())
            zos.closeEntry()
        }
        val pptxHtml = OfficeDocumentRenderer.renderToHtml(
            pptx,
            DocumentFormatHelper.formatForExtension("pptx"),
            tempFolder.newFolder("pptx_media")
        ).html
        assertTrue(pptxHtml.contains("Slide 1"))
        assertTrue(pptxHtml.contains("Welcome Slide"))

        val csv = tempFolder.newFile("data.csv").apply { writeText("Name,Roll\nAman,101") }
        val csvHtml = OfficeDocumentRenderer.renderToHtml(
            csv,
            DocumentFormatHelper.formatForExtension("csv"),
            tempFolder.newFolder("csv_media")
        ).html
        assertTrue(csvHtml.contains("<th>Name</th>"))
        assertTrue(csvHtml.contains("<td>101</td>"))

        val txt = tempFolder.newFile("notes.txt").apply { writeText("System.out.println(\"Hi\");") }
        val txtHtml = OfficeDocumentRenderer.renderToHtml(
            txt,
            DocumentFormatHelper.formatForExtension("txt"),
            tempFolder.newFolder("txt_media")
        ).html
        assertTrue(txtHtml.contains("System.out.println"))
    }
}
