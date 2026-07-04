package com.example.finguard.engine.scan

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * DocumentScanner — Lightweight document analysis for security threats.
 *
 * Scans file content (PDF, DOCX, XLSX, images, text) for:
 *   1. Embedded URLs        → each URL is returned for further Safe Browsing checks
 *   2. Suspicious patterns  → UPI IDs, "OTP", "KYC expired", lottery keywords, etc.
 *   3. File metadata risks  → double extensions, abnormal sizes
 *
 * Uses raw UTF-8 text extraction (no heavy PDF/Office libraries).
 */
object DocumentScanner {

    // ── Data class for results ────────────────────────────────────────
    data class DocumentScanResult(
        val fileName: String,
        val fileSize: Long,
        val extractedUrls: List<String>,
        val maliciousUrls: List<String>,     // filled after Safe Browsing check
        val suspiciousPatterns: List<String>,
        val overallRisk: RiskLevel
    )

    enum class RiskLevel { SAFE, SUSPICIOUS, DANGEROUS }

    // ── Suspicious keyword patterns ───────────────────────────────────
    private val suspiciousKeywords = listOf(
        "otp", "verify your account", "kyc expired", "kyc update",
        "lottery", "you have won", "congratulations winner",
        "click here to claim", "urgent action required",
        "account will be blocked", "suspended",
        "update your pan", "link aadhaar", "refund pending",
        "sbi yono", "banking password", "credit card details",
        "enter cvv", "atm pin", "share otp", "send otp",
        "install this app", "download apk", "screen sharing",
        "anydesk", "teamviewer", "quicksupport"
    )

    // ── UPI ID pattern ────────────────────────────────────────────────
    private val upiRegex = Regex("[a-zA-Z0-9.\\-_]+@[a-zA-Z]{2,}")

    // ── URL extraction pattern ────────────────────────────────────────
    private val urlRegex = Regex(
        "https?://[\\w\\-]+(\\.[\\w\\-]+)+([\\w.,@?^=%&:/~+#\\-]*[\\w@?^=%&/~+#\\-])?"
    )

    // ── Dangerous double extension patterns ───────────────────────────
    private val dangerousExtensions = listOf(
        ".pdf.exe", ".doc.exe", ".xlsx.exe", ".jpg.exe",
        ".pdf.apk", ".doc.apk", ".png.scr", ".pdf.bat",
        ".docm", ".xlsm"  // Macro-enabled Office files
    )

    // ══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ══════════════════════════════════════════════════════════════════

    /**
     * Scans a document picked by the user via content URI.
     *
     * @param context Android context
     * @param uri     Content URI of the selected document
     * @return DocumentScanResult with extracted URLs and suspicious patterns
     */
    fun scanDocument(context: Context, uri: Uri): DocumentScanResult {
        val fileName = getFileName(context, uri) ?: "Unknown file"
        val fileSize = getFileSize(context, uri)

        // ── Step 1: Read raw text content ────────────────────────────
        val textContent = extractTextContent(context, uri)

        // ── Step 2: Extract URLs ─────────────────────────────────────
        val extractedUrls = urlRegex.findAll(textContent)
            .map { it.value }
            .distinct()
            .toList()

        // ── Step 3: Detect suspicious patterns ───────────────────────
        val patterns = mutableListOf<String>()
        val lowerContent = textContent.lowercase()

        // Check keywords
        for (keyword in suspiciousKeywords) {
            if (lowerContent.contains(keyword)) {
                patterns.add("⚠️ Contains suspicious keyword: \"$keyword\"")
            }
        }

        // Check for UPI IDs
        val upiMatches = upiRegex.findAll(textContent)
            .map { it.value }
            .filter { !it.contains("@gmail") && !it.contains("@yahoo") && !it.contains("@hotmail") }
            .toList()
        if (upiMatches.isNotEmpty()) {
            patterns.add("⚠️ Contains UPI ID(s): ${upiMatches.take(3).joinToString(", ")}")
        }

        // ── Step 4: File metadata checks ─────────────────────────────
        val lowerName = fileName.lowercase()

        // Double extension check
        for (ext in dangerousExtensions) {
            if (lowerName.endsWith(ext)) {
                patterns.add("🚨 Dangerous file extension: $ext")
            }
        }

        // Macro-enabled check
        if (lowerName.endsWith(".docm") || lowerName.endsWith(".xlsm")) {
            patterns.add("🚨 Macro-enabled Office file — potential malware vector")
        }

        // Abnormal size check (e.g., a "PDF" that is < 100 bytes is suspicious)
        if (fileSize in 1..99 && (lowerName.endsWith(".pdf") || lowerName.endsWith(".docx"))) {
            patterns.add("⚠️ Abnormally small file size (${fileSize} bytes)")
        }

        // ── Step 5: Determine overall risk ───────────────────────────
        val hasRedFlags = patterns.any { it.startsWith("🚨") }
        val hasAmberFlags = patterns.isNotEmpty()

        val overallRisk = when {
            hasRedFlags -> RiskLevel.DANGEROUS
            extractedUrls.size > 5 || hasAmberFlags -> RiskLevel.SUSPICIOUS
            else -> RiskLevel.SAFE
        }

        return DocumentScanResult(
            fileName = fileName,
            fileSize = fileSize,
            extractedUrls = extractedUrls,
            maliciousUrls = emptyList(),  // Will be filled by ScanActivity after Safe Browsing check
            suspiciousPatterns = patterns,
            overallRisk = overallRisk
        )
    }

    // ══════════════════════════════════════════════════════════════════
    //  PRIVATE HELPERS
    // ══════════════════════════════════════════════════════════════════

    private fun extractTextContent(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                val sb = StringBuilder()
                val buffer = CharArray(8192)
                var charsRead: Int
                // Read up to 1MB of text to avoid OOM
                var totalRead = 0L
                val maxBytes = 1_048_576L
                while (reader.read(buffer).also { charsRead = it } != -1 && totalRead < maxBytes) {
                    sb.append(buffer, 0, charsRead)
                    totalRead += charsRead
                }
                sb.toString()
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun getFileName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) cursor.getString(nameIndex) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getFileSize(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0) cursor.getLong(sizeIndex) else 0L
                } else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
