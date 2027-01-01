package com.mca.csdepartment.utils

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Converts local Office (.docx, .xlsx, .pptx) and text/CSV/RTF files into
 * clean, self-contained HTML for fast in-app offline and online rendering inside WebView.
 */
object OfficeDocumentRenderer {

    data class RenderedDocument(
        val html: String,
        val baseUrl: String
    )

    fun renderToHtml(
        file: File,
        format: DocumentFormatHelper.FileFormatInfo,
        mediaCacheDir: File
    ): RenderedDocument {
        mediaCacheDir.mkdirs()
        return when (format.category) {
            DocumentFormatHelper.FileCategory.DOCX -> renderDocx(file, mediaCacheDir)
            DocumentFormatHelper.FileCategory.XLSX -> renderXlsx(file)
            DocumentFormatHelper.FileCategory.PPTX -> renderPptx(file, mediaCacheDir)
            DocumentFormatHelper.FileCategory.CSV -> renderCsv(file, delimiter = if (format.extension == ".tsv") '\t' else ',')
            DocumentFormatHelper.FileCategory.RTF -> renderRtf(file)
            DocumentFormatHelper.FileCategory.HTML -> RenderedDocument(
                html = file.readText(StandardCharsets.UTF_8),
                baseUrl = "file://${file.parentFile?.absolutePath ?: ""}/"
            )
            DocumentFormatHelper.FileCategory.TEXT_CODE -> renderPlainText(file, format.extension)
            else -> throw UnsupportedOperationException("Unsupported local format: ${format.extension}")
        }
    }

    private fun renderDocx(file: File, mediaCacheDir: File): RenderedDocument {
        ZipFile(file).use { zf ->
            val entries = buildNormalizedEntryMap(zf)
            val docEntry = entries["word/document.xml"]
                ?: throw IllegalStateException("Invalid DOCX: missing word/document.xml")

            val rels = parseRelationships(zf, entries["word/_rels/document.xml.rels"], baseFolder = "word/")
            val styles = parseDocxStyles(zf, entries["word/styles.xml"])
            val numbering = parseDocxNumbering(zf, entries["word/numbering.xml"])
            val extractedMedia = extractMediaEntries(zf, entries, "word/media/", mediaCacheDir)

            val docXml = zf.getInputStream(docEntry).use { parseXml(it) }
            val body = findFirstChildByLocalName(docXml.documentElement, "body")
                ?: throw IllegalStateException("Invalid DOCX: missing body element")

            val htmlBody = StringBuilder()
            var listOpenTag: String? = null

            fun closeOpenList() {
                if (listOpenTag != null) {
                    htmlBody.append("</").append(listOpenTag).append(">\n")
                    listOpenTag = null
                }
            }

            val children = body.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val el = node as Element
                when (localName(el)) {
                    "p" -> {
                        val listType = resolveParagraphListTag(el, numbering)
                        if (listType != null) {
                            if (listOpenTag != listType) {
                                closeOpenList()
                                listOpenTag = listType
                                htmlBody.append('<').append(listType).append(">\n")
                            }
                            htmlBody.append(renderDocxParagraph(el, rels, styles, extractedMedia, asListItem = true))
                        } else {
                            closeOpenList()
                            htmlBody.append(renderDocxParagraph(el, rels, styles, extractedMedia, asListItem = false))
                        }
                    }
                    "tbl" -> {
                        closeOpenList()
                        htmlBody.append(renderDocxTable(el, rels, styles, extractedMedia))
                    }
                }
            }
            closeOpenList()

            val fullHtml = wrapDocumentHtml(
                bodyHtml = "<div class=\"doc-page\">$htmlBody</div>",
                extraCss = DOCX_EXTRA_CSS
            )
            return RenderedDocument(
                html = fullHtml,
                baseUrl = "file://${mediaCacheDir.absolutePath}/"
            )
        }
    }

    private fun renderDocxParagraph(
        pEl: Element,
        rels: Map<String, RelTarget>,
        styles: Map<String, DocxStyle>,
        extractedMedia: Map<String, String>,
        asListItem: Boolean
    ): String {
        val pPr = findFirstChildByLocalName(pEl, "pPr")
        val styleId = pPr?.let { findFirstChildByLocalName(it, "pStyle") }?.let { findAttrLocal(it, "val") }
        val style = styleId?.let { styles[it] }

        val jc = pPr?.let { findFirstChildByLocalName(it, "jc") }?.let { findAttrLocal(it, "val") }
        val alignCss = when (jc?.lowercase()) {
            "center" -> "text-align:center;"
            "right", "end" -> "text-align:right;"
            "both", "justify" -> "text-align:justify;"
            else -> ""
        }

        val shdFill = pPr?.let { findFirstChildByLocalName(it, "shd") }?.let { findAttrLocal(it, "fill") }
        val bgCss = if (!shdFill.isNullOrBlank() && !shdFill.equals("auto", ignoreCase = true) && Regex("^[0-9a-fA-F]{6}$").matches(shdFill)) {
            "background-color:#$shdFill;padding:6px 10px;border-radius:6px;"
        } else ""

        val styleAttr = if (alignCss.isNotEmpty() || bgCss.isNotEmpty()) {
            " style=\"$alignCss$bgCss\""
        } else ""

        val inner = StringBuilder()
        renderParagraphChildren(pEl, rels, extractedMedia, inner, style)

        val content = inner.toString()
        val isEmpty = content.isBlank()

        if (asListItem) {
            return "<li$styleAttr>${if (isEmpty) "&nbsp;" else content}</li>\n"
        }

        val headingTag = resolveHeadingTag(styleId, style)
        if (headingTag != null && !isEmpty) {
            return "<$headingTag$styleAttr>$content</$headingTag>\n"
        }

        return if (isEmpty) {
            "<p class=\"empty-p\">&nbsp;</p>\n"
        } else {
            "<p$styleAttr>$content</p>\n"
        }
    }

    private fun renderParagraphChildren(
        parent: Element,
        rels: Map<String, RelTarget>,
        extractedMedia: Map<String, String>,
        out: StringBuilder,
        paragraphStyle: DocxStyle?
    ) {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            when (localName(el)) {
                "r" -> out.append(renderDocxRun(el, rels, extractedMedia, paragraphStyle))
                "hyperlink" -> {
                    val sb = StringBuilder()
                    renderParagraphChildren(el, rels, extractedMedia, sb, paragraphStyle)
                    out.append("<span class=\"doc-link\">").append(sb).append("</span>")
                }
                "ins", "smartTag", "sdt", "sdtContent" -> {
                    renderParagraphChildren(el, rels, extractedMedia, out, paragraphStyle)
                }
                "AlternateContent" -> {
                    val choice = findFirstChildByLocalName(el, "Choice")
                        ?: findFirstChildByLocalName(el, "Fallback")
                    if (choice != null) {
                        renderParagraphChildren(choice, rels, extractedMedia, out, paragraphStyle)
                    }
                }
            }
        }
    }

    private fun renderDocxRun(
        rEl: Element,
        rels: Map<String, RelTarget>,
        extractedMedia: Map<String, String>,
        paragraphStyle: DocxStyle?
    ): String {
        val rPr = findFirstChildByLocalName(rEl, "rPr")
        val css = StringBuilder()

        val isBold = hasToggleProp(rPr, "b") ?: paragraphStyle?.isBold ?: false
        val isItalic = hasToggleProp(rPr, "i") ?: paragraphStyle?.isItalic ?: false
        val uVal = rPr?.let { findFirstChildByLocalName(it, "u") }?.let { findAttrLocal(it, "val") ?: "single" }
        val isUnderline = uVal != null && !uVal.equals("none", ignoreCase = true)
        val isStrike = hasToggleProp(rPr, "strike") == true || hasToggleProp(rPr, "dstrike") == true

        val colorVal = rPr?.let { findFirstChildByLocalName(it, "color") }?.let { findAttrLocal(it, "val") }
        if (!colorVal.isNullOrBlank() && !colorVal.equals("auto", ignoreCase = true) && Regex("^[0-9a-fA-F]{6}$").matches(colorVal)) {
            css.append("color:#").append(colorVal).append(';')
        }

        val highlightVal = rPr?.let { findFirstChildByLocalName(it, "highlight") }?.let { findAttrLocal(it, "val") }
        val highlightHex = highlightToHex(highlightVal)
        if (highlightHex != null) {
            css.append("background-color:").append(highlightHex).append(";padding:0 2px;")
        }

        val szHalfPts = rPr?.let { findFirstChildByLocalName(it, "sz") }?.let { findAttrLocal(it, "val")?.toIntOrNull() }
        if (szHalfPts != null && szHalfPts in 12..144) {
            val pt = szHalfPts / 2.0
            css.append("font-size:").append(pt).append("pt;")
        }

        val rFonts = rPr?.let { findFirstChildByLocalName(it, "rFonts") }
        val fontName = rFonts?.let { findAttrLocal(it, "ascii") ?: findAttrLocal(it, "hAnsi") }?.lowercase().orEmpty()
        if (fontName.contains("consolas") || fontName.contains("courier") || fontName.contains("mono")) {
            css.append("font-family:monospace;background-color:#f1f5f9;padding:0 3px;border-radius:3px;")
        }

        val vertAlign = rPr?.let { findFirstChildByLocalName(it, "vertAlign") }?.let { findAttrLocal(it, "val") }

        val sb = StringBuilder()
        val children = rEl.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            when (localName(el)) {
                "t", "delText" -> {
                    val raw = el.textContent ?: ""
                    sb.append(escapeHtml(raw).replace("  ", " &nbsp;"))
                }
                "tab" -> sb.append("&nbsp;&nbsp;&nbsp;&nbsp;")
                "br" -> {
                    val brType = findAttrLocal(el, "type")
                    if (brType.equals("page", ignoreCase = true)) {
                        sb.append("<hr class=\"page-break\"/>")
                    } else {
                        sb.append("<br/>")
                    }
                }
                "cr" -> sb.append("<br/>")
                "drawing", "pict" -> {
                    renderDrawingImages(el, rels, extractedMedia, sb)
                    renderTextBoxes(el, rels, extractedMedia, sb)
                }
                "AlternateContent" -> {
                    val choice = findFirstChildByLocalName(el, "Choice")
                        ?: findFirstChildByLocalName(el, "Fallback")
                    if (choice != null) {
                        renderDrawingImages(choice, rels, extractedMedia, sb)
                    }
                }
            }
        }

        var result = sb.toString()
        if (result.isEmpty()) return ""

        if (isBold) result = "<strong>$result</strong>"
        if (isItalic) result = "<em>$result</em>"
        if (isUnderline) result = "<u>$result</u>"
        if (isStrike) result = "<s>$result</s>"
        when (vertAlign?.lowercase()) {
            "superscript" -> result = "<sup>$result</sup>"
            "subscript" -> result = "<sub>$result</sub>"
        }

        return if (css.isNotEmpty()) "<span style=\"$css\">$result</span>" else result
    }

    private fun renderDrawingImages(
        el: Element,
        rels: Map<String, RelTarget>,
        extractedMedia: Map<String, String>,
        out: StringBuilder
    ) {
        val blips = collectDescendantsByLocalName(el, "blip")
        for (blip in blips) {
            val rId = findAttrLocal(blip, "embed") ?: findAttrLocal(blip, "link")
            appendImageForRel(rId, rels, extractedMedia, out)
        }
        val imageDatas = collectDescendantsByLocalName(el, "imagedata")
        for (imgData in imageDatas) {
            val rId = findAttrLocal(imgData, "id")
            appendImageForRel(rId, rels, extractedMedia, out)
        }
    }

    private fun appendImageForRel(
        rId: String?,
        rels: Map<String, RelTarget>,
        extractedMedia: Map<String, String>,
        out: StringBuilder
    ) {
        if (rId.isNullOrBlank()) return
        val rel = rels[rId] ?: return
        val localName = extractedMedia[rel.normalizedPath] ?: return
        out.append("<div class=\"img-wrap\"><img src=\"")
            .append(escapeHtml(localName))
            .append("\" alt=\"Document Image\"/></div>")
    }

    private fun renderTextBoxes(
        el: Element,
        rels: Map<String, RelTarget>,
        extractedMedia: Map<String, String>,
        out: StringBuilder
    ) {
        val boxes = collectDescendantsByLocalName(el, "txbxContent")
        for (box in boxes) {
            val boxContent = StringBuilder()
            val children = box.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE && localName(child as Element) == "p") {
                    boxContent.append(renderDocxParagraph(child, rels, emptyMap(), extractedMedia, asListItem = false))
                }
            }
            if (boxContent.isNotEmpty()) {
                out.append("<div class=\"textbox\">").append(boxContent).append("</div>")
            }
        }
    }

    private fun renderDocxTable(
        tblEl: Element,
        rels: Map<String, RelTarget>,
        styles: Map<String, DocxStyle>,
        extractedMedia: Map<String, String>
    ): String {
        val sb = StringBuilder("<div class=\"table-wrap\"><table>\n")
        val rows = tblEl.childNodes
        for (i in 0 until rows.length) {
            val rowNode = rows.item(i)
            if (rowNode.nodeType != Node.ELEMENT_NODE) continue
            val rowEl = rowNode as Element
            if (localName(rowEl) != "tr") continue

            sb.append("<tr>")
            val cells = rowEl.childNodes
            for (j in 0 until cells.length) {
                val cellNode = cells.item(j)
                if (cellNode.nodeType != Node.ELEMENT_NODE) continue
                val cellEl = cellNode as Element
                if (localName(cellEl) != "tc") continue

                val tcPr = findFirstChildByLocalName(cellEl, "tcPr")
                val gridSpan = tcPr?.let { findFirstChildByLocalName(it, "gridSpan") }
                    ?.let { findAttrLocal(it, "val")?.toIntOrNull() } ?: 1
                val shdFill = tcPr?.let { findFirstChildByLocalName(it, "shd") }
                    ?.let { findAttrLocal(it, "fill") }
                val bgAttr = if (!shdFill.isNullOrBlank() && !shdFill.equals("auto", ignoreCase = true) && Regex("^[0-9a-fA-F]{6}$").matches(shdFill)) {
                    " style=\"background-color:#$shdFill;\""
                } else ""
                val spanAttr = if (gridSpan > 1) " colspan=\"$gridSpan\"" else ""

                sb.append("<td$spanAttr$bgAttr>")
                val cellChildren = cellEl.childNodes
                for (k in 0 until cellChildren.length) {
                    val child = cellChildren.item(k)
                    if (child.nodeType != Node.ELEMENT_NODE) continue
                    val childEl = child as Element
                    when (localName(childEl)) {
                        "p" -> sb.append(renderDocxParagraph(childEl, rels, styles, extractedMedia, asListItem = false))
                        "tbl" -> sb.append(renderDocxTable(childEl, rels, styles, extractedMedia))
                    }
                }
                sb.append("</td>")
            }
            sb.append("</tr>\n")
        }
        sb.append("</table></div>\n")
        return sb.toString()
    }

    private fun renderXlsx(file: File): RenderedDocument {
        ZipFile(file).use { zf ->
            val entries = buildNormalizedEntryMap(zf)
            val sheets = parseXlsxWorkbookSheets(zf, entries)

            val body = StringBuilder()
            if (sheets.isEmpty()) {
                body.append("<div class=\"doc-page\"><p>No worksheet data found.</p></div>")
            } else {
                sheets.forEach { sheet ->
                    body.append("<div class=\"doc-page\" style=\"margin-bottom:16px;\">")
                    body.append("<h2 class=\"sheet-title\">").append(escapeHtml(sheet.name)).append("</h2>")
                    body.append("<div class=\"table-wrap\"><table>")
                    val firstRow = sheet.rows.firstOrNull()
                    for (row in sheet.rows) {
                        body.append("<tr>")
                        val tag = if (row === firstRow) "th" else "td"
                        for (cell in row) {
                            body.append('<').append(tag).append('>')
                                .append(escapeHtml(cell).ifEmpty { "&nbsp;" })
                                .append("</").append(tag).append('>')
                        }
                        body.append("</tr>")
                    }
                    body.append("</table></div></div>")
                }
            }

            return RenderedDocument(
                html = wrapDocumentHtml(body.toString(), DOCX_EXTRA_CSS),
                baseUrl = "file:///"
            )
        }
    }

    private fun renderPptx(file: File, mediaCacheDir: File): RenderedDocument {
        ZipFile(file).use { zf ->
            val entries = buildNormalizedEntryMap(zf)
            val extractedMedia = extractMediaEntries(zf, entries, "ppt/media/", mediaCacheDir)

            val slideKeys = entries.keys
                .filter { Regex("^ppt/slides/slide\\d+\\.xml$").matches(it) }
                .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0 }

            val body = StringBuilder()
            if (slideKeys.isEmpty()) {
                body.append("<div class=\"doc-page\"><p>No slides found in presentation.</p></div>")
            } else {
                slideKeys.forEachIndexed { index, slidePath ->
                    val slideFileName = slidePath.substringAfterLast('/')
                    val relPath = "ppt/slides/_rels/$slideFileName.rels"
                    val rels = parseRelationships(zf, entries[relPath], baseFolder = "ppt/slides/")

                    val slideXml = zf.getInputStream(entries[slidePath]!!).use { parseXml(it) }
                    val paragraphs = collectDescendantsByLocalName(slideXml.documentElement, "p")
                    val blips = collectDescendantsByLocalName(slideXml.documentElement, "blip")

                    body.append("<div class=\"doc-page slide-card\">")
                    body.append("<div class=\"slide-badge\">Slide ${index + 1}</div>")

                    for (p in paragraphs) {
                        val texts = collectDescendantsByLocalName(p, "t")
                            .joinToString("") { it.textContent ?: "" }
                            .trim()
                        if (texts.isNotEmpty()) {
                            body.append("<p>").append(escapeHtml(texts)).append("</p>")
                        }
                    }

                    for (blip in blips) {
                        val rId = findAttrLocal(blip, "embed") ?: findAttrLocal(blip, "link")
                        appendImageForRel(rId, rels, extractedMedia, body)
                    }

                    body.append("</div>")
                }
            }

            return RenderedDocument(
                html = wrapDocumentHtml(body.toString(), DOCX_EXTRA_CSS),
                baseUrl = "file://${mediaCacheDir.absolutePath}/"
            )
        }
    }

    private fun renderCsv(file: File, delimiter: Char): RenderedDocument {
        val lines = file.readLines(StandardCharsets.UTF_8)
        val body = StringBuilder("<div class=\"doc-page\"><div class=\"table-wrap\"><table>")
        lines.forEachIndexed { rowIdx, line ->
            val cells = parseCsvLine(line, delimiter)
            val tag = if (rowIdx == 0) "th" else "td"
            body.append("<tr>")
            for (cell in cells) {
                body.append('<').append(tag).append('>')
                    .append(escapeHtml(cell).ifEmpty { "&nbsp;" })
                    .append("</").append(tag).append('>')
            }
            body.append("</tr>")
        }
        body.append("</table></div></div>")
        return RenderedDocument(wrapDocumentHtml(body.toString(), DOCX_EXTRA_CSS), "file:///")
    }

    private fun renderPlainText(file: File, ext: String): RenderedDocument {
        val text = file.readText(StandardCharsets.UTF_8)
        val escaped = escapeHtml(text)
        val body = "<div class=\"doc-page\"><pre class=\"code-block\">$escaped</pre></div>"
        return RenderedDocument(wrapDocumentHtml(body, DOCX_EXTRA_CSS), "file:///")
    }

    private fun renderRtf(file: File): RenderedDocument {
        val raw = file.readText(StandardCharsets.UTF_8)
        val stripped = raw
            .replace(Regex("\\\\par\\b|\\\\line\\b"), "\n")
            .replace(Regex("\\\\tab\\b"), "\t")
            .replace(Regex("\\\\'[0-9a-fA-F]{2}"), "")
            .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
            .replace("{", "")
            .replace("}", "")
            .trim()
        val body = "<div class=\"doc-page\"><pre class=\"code-block\">${escapeHtml(stripped)}</pre></div>"
        return RenderedDocument(wrapDocumentHtml(body, DOCX_EXTRA_CSS), "file:///")
    }

    // ── Helper structures & parsers ──

    private data class RelTarget(val normalizedPath: String, val isExternal: Boolean)

    private data class DocxStyle(
        val name: String,
        val isBold: Boolean? = null,
        val isItalic: Boolean? = null
    )

    private data class XlsxSheet(val name: String, val rows: List<List<String>>)

    private fun buildNormalizedEntryMap(zf: ZipFile): Map<String, ZipEntry> {
        val map = LinkedHashMap<String, ZipEntry>()
        val entries = zf.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (!entry.isDirectory) {
                map[entry.name.replace('\\', '/').lowercase()] = entry
            }
        }
        return map
    }

    private fun extractMediaEntries(
        zf: ZipFile,
        entries: Map<String, ZipEntry>,
        mediaPrefix: String,
        mediaCacheDir: File
    ): Map<String, String> {
        val result = HashMap<String, String>()
        var fallbackCounter = 0
        for ((normalizedPath, entry) in entries) {
            if (!normalizedPath.startsWith(mediaPrefix)) continue
            val safeName = normalizedPath
                .removePrefix(mediaPrefix)
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifEmpty { "media_${fallbackCounter++}.bin" }
            val outFile = File(mediaCacheDir, safeName)
            if (!outFile.exists() || outFile.length() == 0L) {
                zf.getInputStream(entry).use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
            if (outFile.length() > 0L) {
                result[normalizedPath] = outFile.name
            }
        }
        return result
    }

    private fun parseRelationships(
        zf: ZipFile,
        relsEntry: ZipEntry?,
        baseFolder: String
    ): Map<String, RelTarget> {
        if (relsEntry == null) return emptyMap()
        val map = HashMap<String, RelTarget>()
        try {
            val doc = zf.getInputStream(relsEntry).use { parseXml(it) }
            val nodes = collectDescendantsByLocalName(doc.documentElement, "Relationship")
            for (el in nodes) {
                val id = el.getAttribute("Id")
                val target = el.getAttribute("Target").replace('\\', '/')
                val mode = el.getAttribute("TargetMode")
                if (id.isNotBlank() && target.isNotBlank()) {
                    val isExt = mode.equals("External", ignoreCase = true)
                    val normalized = if (isExt) {
                        target
                    } else {
                        normalizeRelativeZipPath(baseFolder, target)
                    }
                    map[id] = RelTarget(normalized, isExt)
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun normalizeRelativeZipPath(baseFolder: String, target: String): String {
        val combined = if (target.startsWith("/")) {
            target.removePrefix("/")
        } else {
            baseFolder + target
        }
        val parts = ArrayList<String>()
        for (seg in combined.split('/')) {
            when (seg) {
                "", "." -> continue
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/").lowercase()
    }

    private fun parseDocxStyles(zf: ZipFile, stylesEntry: ZipEntry?): Map<String, DocxStyle> {
        if (stylesEntry == null) return emptyMap()
        val map = HashMap<String, DocxStyle>()
        try {
            val doc = zf.getInputStream(stylesEntry).use { parseXml(it) }
            val styleNodes = collectDescendantsByLocalName(doc.documentElement, "style")
            for (el in styleNodes) {
                val styleId = findAttrLocal(el, "styleId") ?: continue
                val name = findFirstChildByLocalName(el, "name")?.let { findAttrLocal(it, "val") }.orEmpty()
                val rPr = findFirstChildByLocalName(el, "rPr")
                val isBold = hasToggleProp(rPr, "b")
                val isItalic = hasToggleProp(rPr, "i")
                map[styleId] = DocxStyle(name = name, isBold = isBold, isItalic = isItalic)
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun parseDocxNumbering(zf: ZipFile, numberingEntry: ZipEntry?): Map<String, String> {
        if (numberingEntry == null) return emptyMap()
        val abstractFormats = HashMap<String, String>()
        val numToTag = HashMap<String, String>()
        try {
            val doc = zf.getInputStream(numberingEntry).use { parseXml(it) }
            val absNodes = collectDescendantsByLocalName(doc.documentElement, "abstractNum")
            for (abs in absNodes) {
                val absId = findAttrLocal(abs, "abstractNumId") ?: continue
                val lvl = findFirstChildByLocalName(abs, "lvl")
                val fmt = lvl?.let { findFirstChildByLocalName(it, "numFmt") }?.let { findAttrLocal(it, "val") }
                val tag = if (fmt.equals("bullet", ignoreCase = true)) "ul" else "ol"
                abstractFormats[absId] = tag
            }
            val numNodes = collectDescendantsByLocalName(doc.documentElement, "num")
            for (num in numNodes) {
                val numId = findAttrLocal(num, "numId") ?: continue
                val absId = findFirstChildByLocalName(num, "abstractNumId")?.let { findAttrLocal(it, "val") }
                numToTag[numId] = abstractFormats[absId] ?: "ul"
            }
        } catch (_: Exception) {
        }
        return numToTag
    }

    private fun resolveParagraphListTag(pEl: Element, numbering: Map<String, String>): String? {
        val pPr = findFirstChildByLocalName(pEl, "pPr") ?: return null
        val numPr = findFirstChildByLocalName(pPr, "numPr") ?: return null
        val numId = findFirstChildByLocalName(numPr, "numId")?.let { findAttrLocal(it, "val") } ?: return "ul"
        if (numId == "0") return null
        return numbering[numId] ?: "ul"
    }

    private fun resolveHeadingTag(styleId: String?, style: DocxStyle?): String? {
        val raw = (style?.name?.ifBlank { styleId } ?: styleId)?.lowercase() ?: return null
        return when {
            raw == "title" -> "h1"
            raw == "subtitle" -> "h2"
            raw.startsWith("heading 1") || raw == "heading1" -> "h1"
            raw.startsWith("heading 2") || raw == "heading2" -> "h2"
            raw.startsWith("heading 3") || raw == "heading3" -> "h3"
            raw.startsWith("heading 4") || raw == "heading4" -> "h4"
            raw.startsWith("heading") -> "h3"
            else -> null
        }
    }

    private fun parseXlsxSharedStrings(zf: ZipFile, entry: ZipEntry?): List<String> {
        if (entry == null) return emptyList()
        val list = ArrayList<String>()
        try {
            val doc = zf.getInputStream(entry).use { parseXml(it) }
            val siNodes = collectDescendantsByLocalName(doc.documentElement, "si")
            for (si in siNodes) {
                val text = collectDescendantsByLocalName(si, "t")
                    .joinToString("") { it.textContent ?: "" }
                list.add(text)
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun parseXlsxWorkbookSheets(zf: ZipFile, entries: Map<String, ZipEntry>): List<XlsxSheet> {
        val sharedStrings = parseXlsxSharedStrings(zf, entries["xl/sharedstrings.xml"])
        val sheetNames = ArrayList<String>()
        val wbEntry = entries["xl/workbook.xml"]
        if (wbEntry != null) {
            try {
                val wbDoc = zf.getInputStream(wbEntry).use { parseXml(it) }
                for (sh in collectDescendantsByLocalName(wbDoc.documentElement, "sheet")) {
                    val name = sh.getAttribute("name")
                    if (name.isNotBlank()) sheetNames.add(name)
                }
            } catch (_: Exception) {
            }
        }

        val worksheetKeys = entries.keys
            .filter { Regex("^xl/worksheets/sheet\\d+\\.xml$").matches(it) }
            .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0 }

        val sheets = ArrayList<XlsxSheet>()
        worksheetKeys.forEachIndexed { idx, path ->
            val doc = zf.getInputStream(entries[path]!!).use { parseXml(it) }
            val rows = ArrayList<List<String>>()
            for (rowEl in collectDescendantsByLocalName(doc.documentElement, "row")) {
                val rowCells = ArrayList<String>()
                var colCursor = 0
                for (cEl in collectDescendantsByLocalName(rowEl, "c")) {
                    val ref = cEl.getAttribute("r")
                    val targetCol = colIndexFromRef(ref) ?: colCursor
                    while (rowCells.size < targetCol) {
                        rowCells.add("")
                    }
                    val type = cEl.getAttribute("t")
                    val valText = when (type) {
                        "s" -> {
                            val ssIdx = findFirstChildByLocalName(cEl, "v")?.textContent?.trim()?.toIntOrNull()
                            if (ssIdx != null && ssIdx in sharedStrings.indices) sharedStrings[ssIdx] else ""
                        }
                        "inlineStr" -> {
                            collectDescendantsByLocalName(cEl, "t").joinToString("") { it.textContent ?: "" }
                        }
                        "b" -> if (findFirstChildByLocalName(cEl, "v")?.textContent?.trim() == "1") "TRUE" else "FALSE"
                        else -> findFirstChildByLocalName(cEl, "v")?.textContent ?: ""
                    }
                    rowCells.add(valText)
                    colCursor = rowCells.size
                }
                if (rowCells.any { it.isNotEmpty() }) {
                    rows.add(rowCells)
                }
            }
            val title = sheetNames.getOrNull(idx) ?: "Sheet ${idx + 1}"
            sheets.add(XlsxSheet(title, rows))
        }
        return sheets
    }

    private fun colIndexFromRef(ref: String?): Int? {
        if (ref.isNullOrBlank()) return null
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return null
        var col = 0
        for (ch in letters) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return col - 1
    }

    private fun parseCsvLine(line: String, delimiter: Char): List<String> {
        val result = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    cur.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (ch == delimiter && !inQuotes) {
                result.add(cur.toString())
                cur.clear()
            } else {
                cur.append(ch)
            }
            i++
        }
        result.add(cur.toString())
        return result
    }

    private fun parseXml(stream: java.io.InputStream): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            try {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            } catch (_: Exception) {
            }
        }
        return factory.newDocumentBuilder().parse(stream)
    }

    private fun localName(el: Element): String {
        return el.localName ?: el.tagName.substringAfter(':')
    }

    private fun findFirstChildByLocalName(parent: Element, name: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) {
                val el = n as Element
                if (localName(el) == name) return el
            }
        }
        return null
    }

    private fun collectDescendantsByLocalName(root: Element, name: String): List<Element> {
        val out = ArrayList<Element>()
        val nodes = root.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (localName(el) == name) {
                out.add(el)
            }
        }
        return out
    }

    private fun findAttrLocal(el: Element?, attrLocalName: String): String? {
        if (el == null) return null
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            val name = attr.localName ?: attr.nodeName.substringAfter(':')
            if (name == attrLocalName) {
                return attr.nodeValue
            }
        }
        return null
    }

    private fun hasToggleProp(rPr: Element?, propName: String): Boolean? {
        val prop = rPr?.let { findFirstChildByLocalName(it, propName) } ?: return null
        val v = findAttrLocal(prop, "val")
        return v == null || (!v.equals("0", ignoreCase = true) && !v.equals("false", ignoreCase = true))
    }

    private fun highlightToHex(name: String?): String? {
        return when (name?.lowercase()) {
            "yellow" -> "#FEF08A"
            "green" -> "#BBF7D0"
            "cyan" -> "#A5F3FC"
            "magenta" -> "#F5D0FE"
            "blue" -> "#BFDBFE"
            "red" -> "#FECACA"
            "lightgray", "light_gray" -> "#E2E8F0"
            else -> null
        }
    }

    private fun escapeHtml(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun wrapDocumentHtml(bodyHtml: String, extraCss: String): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="UTF-8"/>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes"/>
              <style>
                * { box-sizing: border-box; -webkit-user-select: none; user-select: none; }
                body {
                  margin: 0;
                  padding: 12px;
                  background: #0F172A;
                  color: #1E293B;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  font-size: 14.5px;
                  line-height: 1.6;
                  word-wrap: break-word;
                }
                $extraCss
              </style>
            </head>
            <body>
              $bodyHtml
            </body>
            </html>
        """.trimIndent()
    }

    private const val DOCX_EXTRA_CSS = """
        .doc-page {
          background: #FFFFFF;
          border-radius: 10px;
          padding: 18px 16px;
          max-width: 860px;
          margin: 0 auto;
          box-shadow: 0 4px 16px rgba(0, 0, 0, 0.25);
        }
        .slide-card {
          margin-bottom: 16px;
          border-top: 4px solid #2563EB;
        }
        .slide-badge {
          display: inline-block;
          background: #DBEAFE;
          color: #1D4ED8;
          font-weight: 700;
          font-size: 12px;
          padding: 3px 10px;
          border-radius: 999px;
          margin-bottom: 10px;
        }
        .sheet-title {
          margin-top: 0;
          color: #1E3A8A;
          border-bottom: 2px solid #E2E8F0;
          padding-bottom: 6px;
        }
        h1, h2, h3, h4 {
          color: #0F172A;
          margin: 14px 0 8px 0;
          line-height: 1.3;
        }
        h1 { font-size: 20px; }
        h2 { font-size: 17.5px; }
        h3 { font-size: 15.5px; }
        p { margin: 0 0 8px 0; }
        p.empty-p { margin: 0 0 4px 0; line-height: 0.6; }
        ul, ol { margin: 6px 0 10px 0; padding-left: 22px; }
        li { margin-bottom: 4px; }
        .doc-link { color: #2563EB; text-decoration: underline; }
        .img-wrap {
          margin: 10px 0;
          text-align: center;
        }
        .img-wrap img {
          max-width: 100%;
          height: auto;
          border-radius: 6px;
          border: 1px solid #E2E8F0;
        }
        .table-wrap {
          width: 100%;
          overflow-x: auto;
          margin: 10px 0;
        }
        table {
          width: 100%;
          border-collapse: collapse;
          font-size: 13px;
        }
        th, td {
          border: 1px solid #CBD5E1;
          padding: 7px 9px;
          text-align: left;
          vertical-align: top;
        }
        th {
          background: #EFF6FF;
          color: #1E3A8A;
          font-weight: 700;
        }
        .textbox {
          border: 1px solid #CBD5E1;
          background: #F8FAFC;
          border-radius: 8px;
          padding: 10px;
          margin: 8px 0;
        }
        .code-block {
          white-space: pre-wrap;
          word-break: break-word;
          font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
          font-size: 13px;
          line-height: 1.55;
          background: #F8FAFC;
          border: 1px solid #E2E8F0;
          border-radius: 8px;
          padding: 12px;
          margin: 0;
        }
        hr.page-break {
          border: none;
          border-top: 2px dashed #CBD5E1;
          margin: 18px 0;
        }
    """
}
