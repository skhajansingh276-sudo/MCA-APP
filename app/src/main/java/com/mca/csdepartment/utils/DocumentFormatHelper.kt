package com.mca.csdepartment.utils

import com.mca.csdepartment.network.HttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * Shared utility for resolving Google Drive/Docs links, detecting true file formats
 * (from HTTP headers, URLs, magic bytes, and OOXML ZIP contents), and building
 * safe download filenames preserving the original file format.
 */
object DocumentFormatHelper {

    enum class DriveUrlKind {
        GOOGLE_DOC,
        GOOGLE_SHEET,
        GOOGLE_SLIDE,
        GOOGLE_DRIVE_FILE,
        OTHER
    }

    enum class FileCategory {
        PDF,
        IMAGE,
        DOCX,
        XLSX,
        PPTX,
        LEGACY_OFFICE,
        CSV,
        RTF,
        TEXT_CODE,
        HTML,
        OTHER
    }

    data class ParsedDriveUrl(
        val fileId: String?,
        val kind: DriveUrlKind
    )

    data class FileFormatInfo(
        val extension: String,
        val mimeType: String,
        val category: FileCategory,
        val displayLabel: String
    )

    data class ResolvedRemoteFile(
        val downloadUrl: String,
        val finalUrl: String,
        val serverFileName: String?,
        val format: FileFormatInfo
    )

    private val KNOWN_EXTENSIONS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "odt", "ods", "odp", "rtf", "txt", "csv", "tsv",
        "md", "json", "xml", "log", "html", "htm",
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg",
        "zip", "rar", "7z", "c", "cpp", "java", "py", "kt", "js", "css"
    )

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "json", "xml", "log", "c", "cpp", "h", "hpp",
        "java", "kt", "py", "js", "ts", "css", "sql", "sh", "yaml", "yml", "ini", "conf"
    )

    fun extractGoogleDriveFileId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return parseDriveUrl(url).fileId
    }

    fun parseDriveUrl(url: String): ParsedDriveUrl {
        val trimmed = url.trim()
        val lower = trimmed.lowercase()

        val docMatch = Regex("docs\\.google\\.com/document/d/([a-zA-Z0-9_-]+)").find(trimmed)
        if (docMatch != null) {
            return ParsedDriveUrl(docMatch.groupValues[1], DriveUrlKind.GOOGLE_DOC)
        }

        val sheetMatch = Regex("docs\\.google\\.com/spreadsheets/d/([a-zA-Z0-9_-]+)").find(trimmed)
        if (sheetMatch != null) {
            return ParsedDriveUrl(sheetMatch.groupValues[1], DriveUrlKind.GOOGLE_SHEET)
        }

        val slideMatch = Regex("docs\\.google\\.com/presentation/d/([a-zA-Z0-9_-]+)").find(trimmed)
        if (slideMatch != null) {
            return ParsedDriveUrl(slideMatch.groupValues[1], DriveUrlKind.GOOGLE_SLIDE)
        }

        if (lower.contains("drive.google.com") || lower.contains("docs.google.com") || lower.contains("drive.usercontent.google.com")) {
            val patterns = listOf(
                Regex("/file/d/([a-zA-Z0-9_-]+)"),
                Regex("/d/([a-zA-Z0-9_-]+)"),
                Regex("[?&]id=([a-zA-Z0-9_-]+)")
            )
            for (pattern in patterns) {
                val match = pattern.find(trimmed)
                if (match != null && match.groupValues.size > 1) {
                    return ParsedDriveUrl(match.groupValues[1], DriveUrlKind.GOOGLE_DRIVE_FILE)
                }
            }
        }

        return ParsedDriveUrl(null, DriveUrlKind.OTHER)
    }

    /**
     * Returns ordered candidate URLs to download the original file format.
     */
    fun getDownloadCandidateUrls(rawUrl: String): List<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return emptyList()

        val parsed = parseDriveUrl(trimmed)
        val fileId = parsed.fileId ?: return listOf(trimmed)

        val candidates = mutableListOf(
            "https://drive.google.com/uc?export=download&confirm=t&id=$fileId"
        )
        when (parsed.kind) {
            DriveUrlKind.GOOGLE_DOC ->
                candidates.add("https://docs.google.com/document/d/$fileId/export?format=docx")
            DriveUrlKind.GOOGLE_SHEET ->
                candidates.add("https://docs.google.com/spreadsheets/d/$fileId/export?format=xlsx")
            DriveUrlKind.GOOGLE_SLIDE ->
                candidates.add("https://docs.google.com/presentation/d/$fileId/export?format=pptx")
            else -> Unit
        }
        return candidates
    }

    /**
     * Returns an export-to-PDF URL when viewing Google Docs/Sheets/Slides if direct rendering is unavailable.
     */
    fun getGooglePdfExportUrl(rawUrl: String): String? {
        val parsed = parseDriveUrl(rawUrl.trim())
        val fileId = parsed.fileId ?: return null
        return when (parsed.kind) {
            DriveUrlKind.GOOGLE_DOC -> "https://docs.google.com/document/d/$fileId/export?format=pdf"
            DriveUrlKind.GOOGLE_SHEET -> "https://docs.google.com/spreadsheets/d/$fileId/export?format=pdf"
            DriveUrlKind.GOOGLE_SLIDE -> "https://docs.google.com/presentation/d/$fileId/export?format=pdf"
            else -> null
        }
    }

    /**
     * Returns an embeddable online preview URL for WebView fallback.
     */
    fun getWebPreviewUrl(rawUrl: String): String {
        val parsed = parseDriveUrl(rawUrl.trim())
        val fileId = parsed.fileId
        if (fileId != null) {
            return when (parsed.kind) {
                DriveUrlKind.GOOGLE_DOC -> "https://docs.google.com/document/d/$fileId/preview"
                DriveUrlKind.GOOGLE_SHEET -> "https://docs.google.com/spreadsheets/d/$fileId/preview"
                DriveUrlKind.GOOGLE_SLIDE -> "https://docs.google.com/presentation/d/$fileId/preview"
                else -> "https://drive.google.com/file/d/$fileId/preview"
            }
        }
        val encoded = java.net.URLEncoder.encode(rawUrl.trim(), "UTF-8")
        return "https://docs.google.com/gview?embedded=true&url=$encoded"
    }

    fun isImageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val ext = extractExtensionFromUrl(url)
        return ext != null && IMAGE_EXTENSIONS.contains(ext)
    }

    fun getDisplayTypeLabel(title: String?, fileUrl: String?): String {
        val url = fileUrl?.trim().orEmpty()
        val parsed = parseDriveUrl(url)
        val ext = extractExtensionFromUrl(url)
        val lowerTitle = title?.lowercase().orEmpty()

        return when {
            ext != null && IMAGE_EXTENSIONS.contains(ext) -> "Image Document"
            ext == "docx" || ext == "doc" || ext == "odt" || ext == "rtf" ||
                parsed.kind == DriveUrlKind.GOOGLE_DOC || lowerTitle.contains("word") -> "Word Document"
            ext == "xlsx" || ext == "xls" || ext == "ods" || ext == "csv" ||
                parsed.kind == DriveUrlKind.GOOGLE_SHEET -> "Spreadsheet"
            ext == "pptx" || ext == "ppt" || ext == "odp" ||
                parsed.kind == DriveUrlKind.GOOGLE_SLIDE -> "Presentation"
            ext == "pdf" -> "PDF Document"
            ext != null && TEXT_EXTENSIONS.contains(ext) -> "Text Document"
            parsed.fileId != null -> "Study Document"
            else -> "Document"
        }
    }

    /**
     * Probes the remote URL (reading headers and only a small prefix of the body)
     * to discover the real download URL, filename, MIME type, and file extension.
     */
    fun resolveRemoteFile(rawUrl: String): ResolvedRemoteFile {
        val candidates = getDownloadCandidateUrls(rawUrl)
        for (candidate in candidates) {
            try {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
                    .build()

                HttpClient.instance.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use

                    val contentType = response.header("Content-Type")
                    val contentDisposition = response.header("Content-Disposition")
                    val serverFileName = parseContentDispositionFileName(contentDisposition)
                    val finalUrl = response.request.url.toString()

                    val body = response.body ?: return@use
                    val prefixBuffer = ByteArray(16 * 1024)
                    var totalRead = 0
                    body.byteStream().use { stream ->
                        while (totalRead < prefixBuffer.size) {
                            val n = stream.read(prefixBuffer, totalRead, prefixBuffer.size - totalRead)
                            if (n <= 0) break
                            totalRead += n
                        }
                    }
                    val prefixBytes = prefixBuffer.copyOf(totalRead)

                    // Skip Google Drive HTML interstitial/error pages unless the original URL is genuinely HTML
                    if (isDriveHtmlInterstitial(prefixBytes, contentType, rawUrl, serverFileName)) {
                        return@use
                    }

                    val format = detectFormat(
                        headerBytes = prefixBytes,
                        file = null,
                        rawUrl = rawUrl,
                        finalUrl = finalUrl,
                        serverFileName = serverFileName,
                        contentType = contentType
                    )

                    return ResolvedRemoteFile(
                        downloadUrl = candidate,
                        finalUrl = finalUrl,
                        serverFileName = serverFileName,
                        format = format
                    )
                }
            } catch (_: Exception) {
                // Try next candidate
            }
        }

        // Offline / probe-failed fallback based on URL & kind hints
        val fallbackFormat = detectFormat(
            headerBytes = ByteArray(0),
            file = null,
            rawUrl = rawUrl,
            finalUrl = rawUrl,
            serverFileName = null,
            contentType = null
        )
        val fallbackUrl = candidates.firstOrNull() ?: rawUrl.trim()
        return ResolvedRemoteFile(
            downloadUrl = fallbackUrl,
            finalUrl = fallbackUrl,
            serverFileName = null,
            format = fallbackFormat
        )
    }

    /**
     * Inspects an already-downloaded local file using its magic bytes, ZIP central directory,
     * optional HTTP metadata, and source URL.
     */
    fun inspectLocalFile(
        file: File,
        rawUrl: String = "",
        serverFileName: String? = null,
        contentType: String? = null
    ): FileFormatInfo {
        val header = ByteArray(16 * 1024)
        var readCount = 0
        if (file.exists() && file.length() > 0) {
            try {
                file.inputStream().use { stream ->
                    while (readCount < header.size) {
                        val n = stream.read(header, readCount, header.size - readCount)
                        if (n <= 0) break
                        readCount += n
                    }
                }
            } catch (_: Exception) {
            }
        }
        return detectFormat(
            headerBytes = header.copyOf(readCount),
            file = file,
            rawUrl = rawUrl,
            finalUrl = rawUrl,
            serverFileName = serverFileName,
            contentType = contentType
        )
    }

    /**
     * Builds a clean local filename preserving the actual format extension (e.g. "Word File.docx").
     */
    fun buildDownloadFileName(
        title: String,
        rawUrl: String,
        resolvedExt: String,
        serverFileName: String? = null
    ): String {
        val sanitizedTitle = title
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .trim()
            .ifEmpty { "Document" }

        val cleanExt = resolvedExt.trim().lowercase().let {
            if (it.isEmpty()) "" else if (it.startsWith(".")) it else ".$it"
        }

        val effectiveExt = if (cleanExt.isNotEmpty()) {
            cleanExt
        } else {
            val fromServer = extractExtensionFromFileName(serverFileName)
            val fromUrl = extractExtensionFromUrl(rawUrl)
            val ext = fromServer ?: fromUrl
            if (ext != null) ".$ext" else ".pdf"
        }

        val currentExt = extractExtensionFromFileName(sanitizedTitle)?.lowercase()
        val baseTitle = if (currentExt != null && KNOWN_EXTENSIONS.contains(currentExt)) {
            sanitizedTitle.substringBeforeLast('.')
        } else {
            sanitizedTitle
        }

        return "$baseTitle$effectiveExt"
    }

    fun isDriveHtmlInterstitial(
        bytes: ByteArray,
        contentType: String?,
        rawUrl: String,
        serverFileName: String?
    ): Boolean {
        val urlExt = extractExtensionFromUrl(rawUrl)
        val serverExt = extractExtensionFromFileName(serverFileName)
        if (urlExt == "html" || urlExt == "htm" || serverExt == "html" || serverExt == "htm") {
            return false
        }
        val ctLower = contentType?.lowercase().orEmpty()
        val looksLikeDrive = rawUrl.contains("drive.google.com", ignoreCase = true) ||
            rawUrl.contains("docs.google.com", ignoreCase = true) ||
            rawUrl.contains("googleusercontent.com", ignoreCase = true)
        if (looksLikeDrive && ctLower.contains("text/html")) {
            return true
        }
        if (bytes.isNotEmpty()) {
            val headText = String(bytes, 0, minOf(bytes.size, 512), StandardCharsets.UTF_8).trimStart().lowercase()
            if (looksLikeDrive && (headText.startsWith("<!doctype html") || headText.startsWith("<html"))) {
                return true
            }
        }
        return false
    }

    fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null

        val utf8Match = Regex("filename\\*\\s*=\\s*(?:UTF-8|utf-8)''([^;\\r\\n]+)").find(header)
        if (utf8Match != null) {
            return try {
                URLDecoder.decode(utf8Match.groupValues[1].trim().trim('"'), "UTF-8")
            } catch (_: Exception) {
                utf8Match.groupValues[1].trim().trim('"')
            }
        }

        val quotedMatch = Regex("filename\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(header)
        if (quotedMatch != null) {
            return quotedMatch.groupValues[1].trim()
        }

        val plainMatch = Regex("filename\\s*=\\s*([^;\\r\\n]+)", RegexOption.IGNORE_CASE).find(header)
        if (plainMatch != null) {
            return plainMatch.groupValues[1].trim().trim('"')
        }

        return null
    }

    fun extractExtensionFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val path = url.substringBefore('?').substringBefore('#')
        val lastSegment = path.substringAfterLast('/')
        return extractExtensionFromFileName(lastSegment)
    }

    fun extractExtensionFromFileName(fileName: String?): String? {
        if (fileName.isNullOrBlank()) return null
        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex >= fileName.length - 1) return null
        val ext = fileName.substring(dotIndex + 1).lowercase().trim()
        return if (ext.length in 1..6 && ext.all { it.isLetterOrDigit() }) ext else null
    }

    private fun detectFormat(
        headerBytes: ByteArray,
        file: File?,
        rawUrl: String,
        finalUrl: String,
        serverFileName: String?,
        contentType: String?
    ): FileFormatInfo {
        // 1. Magic bytes checks (highest authority for binary payloads)
        if (startsWithAscii(headerBytes, "%PDF")) {
            return formatForExtension("pdf")
        }
        if (headerBytes.size >= 3 &&
            (headerBytes[0].toInt() and 0xFF) == 0xFF &&
            (headerBytes[1].toInt() and 0xFF) == 0xD8 &&
            (headerBytes[2].toInt() and 0xFF) == 0xFF
        ) {
            return formatForExtension("jpg")
        }
        if (headerBytes.size >= 4 &&
            (headerBytes[0].toInt() and 0xFF) == 0x89 &&
            headerBytes[1].toInt() == 0x50 &&
            headerBytes[2].toInt() == 0x4E &&
            headerBytes[3].toInt() == 0x47
        ) {
            return formatForExtension("png")
        }
        if (startsWithAscii(headerBytes, "GIF87a") || startsWithAscii(headerBytes, "GIF89a")) {
            return formatForExtension("gif")
        }
        if (headerBytes.size >= 12 &&
            startsWithAscii(headerBytes, "RIFF") &&
            String(headerBytes, 8, 4, StandardCharsets.US_ASCII) == "WEBP"
        ) {
            return formatForExtension("webp")
        }
        if (headerBytes.size >= 2 && headerBytes[0].toInt() == 0x42 && headerBytes[1].toInt() == 0x4D) {
            return formatForExtension("bmp")
        }
        if (startsWithAscii(headerBytes, "{\\rtf")) {
            return formatForExtension("rtf")
        }

        // 2. ZIP / OOXML / OpenDocument detection (PK\x03\x04 or PK\x05\x06)
        val isZipMagic = headerBytes.size >= 4 &&
            headerBytes[0].toInt() == 0x50 &&
            headerBytes[1].toInt() == 0x4B &&
            (headerBytes[2].toInt() == 0x03 || headerBytes[2].toInt() == 0x05) &&
            (headerBytes[3].toInt() == 0x04 || headerBytes[3].toInt() == 0x06)

        if (isZipMagic) {
            val zipExt = detectOfficeZipExtension(file, headerBytes)
            if (zipExt != null) {
                return formatForExtension(zipExt)
            }
        }

        // 3. Legacy OLE2 binary Office formats (.doc, .xls, .ppt)
        val isOle2 = headerBytes.size >= 8 &&
            (headerBytes[0].toInt() and 0xFF) == 0xD0 &&
            (headerBytes[1].toInt() and 0xFF) == 0xCF &&
            (headerBytes[2].toInt() and 0xFF) == 0x11 &&
            (headerBytes[3].toInt() and 0xFF) == 0xE0

        if (isOle2) {
            val hintExt = extractExtensionFromFileName(serverFileName)
                ?: extensionFromMime(contentType)
                ?: extractExtensionFromUrl(finalUrl)
                ?: extractExtensionFromUrl(rawUrl)
            return when (hintExt) {
                "xls", "ppt", "doc" -> formatForExtension(hintExt)
                else -> when (parseDriveUrl(rawUrl).kind) {
                    DriveUrlKind.GOOGLE_SHEET -> formatForExtension("xls")
                    DriveUrlKind.GOOGLE_SLIDE -> formatForExtension("ppt")
                    else -> formatForExtension("doc")
                }
            }
        }

        // 4. Server filename / Content-Type / URL extension
        val serverExt = extractExtensionFromFileName(serverFileName)
        if (serverExt != null && KNOWN_EXTENSIONS.contains(serverExt)) {
            return formatForExtension(serverExt)
        }

        val mimeExt = extensionFromMime(contentType)
        if (mimeExt != null) {
            return formatForExtension(mimeExt)
        }

        val finalUrlExt = extractExtensionFromUrl(finalUrl)
        if (finalUrlExt != null && KNOWN_EXTENSIONS.contains(finalUrlExt)) {
            return formatForExtension(finalUrlExt)
        }

        val rawUrlExt = extractExtensionFromUrl(rawUrl)
        if (rawUrlExt != null && KNOWN_EXTENSIONS.contains(rawUrlExt)) {
            return formatForExtension(rawUrlExt)
        }

        if (isZipMagic) {
            return when (parseDriveUrl(rawUrl).kind) {
                DriveUrlKind.GOOGLE_DOC -> formatForExtension("docx")
                DriveUrlKind.GOOGLE_SHEET -> formatForExtension("xlsx")
                DriveUrlKind.GOOGLE_SLIDE -> formatForExtension("pptx")
                else -> formatForExtension("zip")
            }
        }

        // 5. Fallback for plain text content if bytes are mostly printable UTF-8
        if (headerBytes.isNotEmpty() && looksLikePlainText(headerBytes)) {
            val headText = String(headerBytes, 0, minOf(headerBytes.size, 512), StandardCharsets.UTF_8).trimStart().lowercase()
            if (headText.startsWith("<!doctype html") || headText.startsWith("<html")) {
                return formatForExtension("html")
            }
            if (headText.startsWith("{") || headText.startsWith("[")) {
                return formatForExtension("json")
            }
            if (headText.startsWith("<?xml")) {
                return formatForExtension("xml")
            }
            return formatForExtension("txt")
        }

        // 6. Drive URL kind hint when nothing else resolved
        return when (parseDriveUrl(rawUrl).kind) {
            DriveUrlKind.GOOGLE_DOC -> formatForExtension("docx")
            DriveUrlKind.GOOGLE_SHEET -> formatForExtension("xlsx")
            DriveUrlKind.GOOGLE_SLIDE -> formatForExtension("pptx")
            else -> FileFormatInfo(
                extension = "",
                mimeType = contentType?.substringBefore(';')?.trim()?.ifEmpty { "application/octet-stream" }
                    ?: "application/octet-stream",
                category = FileCategory.OTHER,
                displayLabel = "Document"
            )
        }
    }

    private fun detectOfficeZipExtension(file: File?, headerBytes: ByteArray): String? {
        val entryNames = mutableListOf<String>()

        if (file != null && file.exists() && file.length() > 0) {
            try {
                ZipFile(file).use { zf ->
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val zipEntry = entries.nextElement()
                        val name = zipEntry.name.replace('\\', '/').lowercase()
                        entryNames.add(name)
                        if (name == "mimetype") {
                            val mimeText = zf.getInputStream(zipEntry)?.bufferedReader()?.readText()?.trim()?.lowercase()
                            when {
                                mimeText?.contains("opendocument.text") == true -> return "odt"
                                mimeText?.contains("opendocument.spreadsheet") == true -> return "ods"
                                mimeText?.contains("opendocument.presentation") == true -> return "odp"
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (entryNames.isEmpty() && headerBytes.isNotEmpty()) {
            try {
                ZipInputStream(ByteArrayInputStream(headerBytes)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        entryNames.add(entry.name.replace('\\', '/').lowercase())
                        entry = zis.nextEntry
                    }
                }
            } catch (_: Exception) {
                // Truncated prefix stream is expected; fallback to raw ASCII substring scan below
            }
            if (entryNames.isEmpty()) {
                val ascii = String(headerBytes, StandardCharsets.ISO_8859_1).replace('\\', '/').lowercase()
                if (ascii.contains("word/")) return "docx"
                if (ascii.contains("xl/")) return "xlsx"
                if (ascii.contains("ppt/")) return "pptx"
                if (ascii.contains("opendocument.text")) return "odt"
                if (ascii.contains("opendocument.spreadsheet")) return "ods"
                if (ascii.contains("opendocument.presentation")) return "odp"
            }
        }

        return when {
            entryNames.any { it.startsWith("word/") || it == "word/document.xml" } -> "docx"
            entryNames.any { it.startsWith("xl/") || it == "xl/workbook.xml" } -> "xlsx"
            entryNames.any { it.startsWith("ppt/") || it == "ppt/presentation.xml" } -> "pptx"
            else -> null
        }
    }

    fun formatForExtension(extInput: String): FileFormatInfo {
        val ext = extInput.trim().lowercase().removePrefix(".")
        return when (ext) {
            "pdf" -> FileFormatInfo(".pdf", "application/pdf", FileCategory.PDF, "PDF Document")
            "docx" -> FileFormatInfo(
                ".docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                FileCategory.DOCX,
                "Word Document"
            )
            "doc" -> FileFormatInfo(".doc", "application/msword", FileCategory.LEGACY_OFFICE, "Word Document")
            "xlsx" -> FileFormatInfo(
                ".xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                FileCategory.XLSX,
                "Excel Spreadsheet"
            )
            "xls" -> FileFormatInfo(".xls", "application/vnd.ms-excel", FileCategory.LEGACY_OFFICE, "Excel Spreadsheet")
            "pptx" -> FileFormatInfo(
                ".pptx",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                FileCategory.PPTX,
                "PowerPoint Presentation"
            )
            "ppt" -> FileFormatInfo(".ppt", "application/vnd.ms-powerpoint", FileCategory.LEGACY_OFFICE, "PowerPoint Presentation")
            "odt" -> FileFormatInfo(".odt", "application/vnd.oasis.opendocument.text", FileCategory.LEGACY_OFFICE, "OpenDocument Text")
            "ods" -> FileFormatInfo(".ods", "application/vnd.oasis.opendocument.spreadsheet", FileCategory.LEGACY_OFFICE, "OpenDocument Sheet")
            "odp" -> FileFormatInfo(".odp", "application/vnd.oasis.opendocument.presentation", FileCategory.LEGACY_OFFICE, "OpenDocument Slides")
            "rtf" -> FileFormatInfo(".rtf", "application/rtf", FileCategory.RTF, "Rich Text Document")
            "csv" -> FileFormatInfo(".csv", "text/csv", FileCategory.CSV, "CSV Table")
            "tsv" -> FileFormatInfo(".tsv", "text/tab-separated-values", FileCategory.CSV, "TSV Table")
            "html", "htm" -> FileFormatInfo(".$ext", "text/html", FileCategory.HTML, "HTML Document")
            "jpg", "jpeg" -> FileFormatInfo(".$ext", "image/jpeg", FileCategory.IMAGE, "Image Document")
            "png" -> FileFormatInfo(".png", "image/png", FileCategory.IMAGE, "Image Document")
            "gif" -> FileFormatInfo(".gif", "image/gif", FileCategory.IMAGE, "Image Document")
            "webp" -> FileFormatInfo(".webp", "image/webp", FileCategory.IMAGE, "Image Document")
            "bmp" -> FileFormatInfo(".bmp", "image/bmp", FileCategory.IMAGE, "Image Document")
            "svg" -> FileFormatInfo(".svg", "image/svg+xml", FileCategory.HTML, "SVG Image")
            "zip" -> FileFormatInfo(".zip", "application/zip", FileCategory.OTHER, "ZIP Archive")
            else -> {
                if (TEXT_EXTENSIONS.contains(ext)) {
                    val mime = when (ext) {
                        "json" -> "application/json"
                        "xml" -> "application/xml"
                        else -> "text/plain"
                    }
                    FileFormatInfo(".$ext", mime, FileCategory.TEXT_CODE, "Text Document")
                } else {
                    FileFormatInfo(".$ext", "application/octet-stream", FileCategory.OTHER, "Document")
                }
            }
        }
    }

    private fun extensionFromMime(contentType: String?): String? {
        if (contentType.isNullOrBlank()) return null
        val mime = contentType.substringBefore(';').trim().lowercase()
        return when (mime) {
            "application/pdf" -> "pdf"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/msword" -> "doc"
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
            "application/vnd.ms-excel" -> "xls"
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
            "application/vnd.ms-powerpoint" -> "ppt"
            "application/vnd.oasis.opendocument.text" -> "odt"
            "application/vnd.oasis.opendocument.spreadsheet" -> "ods"
            "application/vnd.oasis.opendocument.presentation" -> "odp"
            "application/rtf", "text/rtf" -> "rtf"
            "text/csv" -> "csv"
            "text/tab-separated-values" -> "tsv"
            "text/plain" -> "txt"
            "text/markdown" -> "md"
            "application/json", "text/json" -> "json"
            "application/xml", "text/xml" -> "xml"
            "text/html" -> "html"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            "image/bmp" -> "bmp"
            "image/svg+xml" -> "svg"
            "application/zip", "application/x-zip-compressed" -> "zip"
            else -> null
        }
    }

    private fun startsWithAscii(bytes: ByteArray, prefix: String): Boolean {
        if (bytes.size < prefix.length) return false
        for (i in prefix.indices) {
            if (bytes[i].toInt().toChar() != prefix[i]) return false
        }
        return true
    }

    private fun looksLikePlainText(bytes: ByteArray): Boolean {
        var nonPrintable = 0
        val sampleSize = minOf(bytes.size, 1024)
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 0x09 || (b in 0x0E..0x1F && b != 0x1B)) {
                nonPrintable++
            }
        }
        return nonPrintable * 20 < sampleSize
    }
}
