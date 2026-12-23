package com.example.hub

import android.app.Activity
import android.app.KeyguardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.SystemClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.Locale
import java.util.UUID

private const val HYBRID_TAG = "KairoHybrid"
private const val IMAGE_MODEL = "gemini-nano-banana-2.1"
private const val FAST_TEXT_MODEL = "gemini-3.5-flash-lite"
private const val IMAGE_TIMEOUT_MS = 60_000L

// --- 1. REAL GEMINI IMAGE STUDIO (Text-to-Image + Image Editing) ---
object ImageStudioEngine {

    private fun buildImageModel(ratio: StudioAspectRatio): GenerativeModel {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            when (ratio) {
                StudioAspectRatio.SQUARE -> Unit
                StudioAspectRatio.LANDSCAPE -> {
                    imageConfig = ImageConfig.builder()
                        .setAspectRatio(AspectRatio.LANDSCAPE_16x9)
                        .setImageSize(ImageSize.SIZE_1K)
                        .build()
                }
                StudioAspectRatio.PORTRAIT -> {
                    imageConfig = ImageConfig.builder()
                        .setAspectRatio(AspectRatio.PORTRAIT_9x16)
                        .setImageSize(ImageSize.SIZE_1K)
                        .build()
                }
            }
        }
        return Firebase.ai.generativeModel(
            modelName = IMAGE_MODEL,
            generationConfig = config
        )
    }

    suspend fun generate(prompt: String, ratio: StudioAspectRatio): Bitmap {
        val model = buildImageModel(ratio)
        return try {
            withTimeout(IMAGE_TIMEOUT_MS) {
                val resp = model.generateContent(prompt.trim())
                resp.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
                    ?: error("No image was returned. Try refining your prompt.")
            }
        } catch (e: TimeoutCancellationException) {
            error("Image generation timed out after 60 seconds.")
        } catch (e: QuotaExceededException) {
            error("Image quota limit reached. Upgrade to Blaze plan or try later.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(HYBRID_TAG, "Image generation failed", e)
            error(e.localizedMessage ?: "Image generation failed.")
        }
    }

    suspend fun edit(bitmap: Bitmap, instruction: String, ratio: StudioAspectRatio): Bitmap {
        val model = buildImageModel(ratio)
        return try {
            withTimeout(IMAGE_TIMEOUT_MS) {
                val resp = model.generateContent(
                    content {
                        image(bitmap)
                        text(instruction.trim().ifBlank { "Enhance lighting, clarity, and studio polish." })
                    }
                )
                resp.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
                    ?: error("No edited image was returned.")
            }
        } catch (e: TimeoutCancellationException) {
            error("Image edit timed out after 60 seconds.")
        } catch (e: QuotaExceededException) {
            error("Image quota limit reached. Try again later.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(HYBRID_TAG, "Image edit failed", e)
            error(e.localizedMessage ?: "Image editing failed.")
        }
    }

    suspend fun saveToGallery(context: Context, bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val name = "Kairo_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Kairo")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create Gallery entry.")
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: error("Could not write image data.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            "Saved to Pictures/Kairo/$name"
        }
    }
}

// --- 2. ARTIFACT EXTRACTOR & SAFE HTML PREVIEW ---
object ArtifactExtractor {
    private val FENCE_REGEX = Regex("```([a-zA-Z0-9_\\-+]*)[ \\t]*\\r?\\n([\\s\\S]*?)```")

    fun extract(markdown: String): List<ExtractedArtifact> {
        val out = mutableListOf<ExtractedArtifact>()
        FENCE_REGEX.findAll(markdown).forEachIndexed { idx, match ->
            val lang = match.groupValues[1].trim().lowercase(Locale.ROOT).ifBlank { "text" }
            val code = match.groupValues[2].trim()
            if (code.length >= 12) {
                val previewable = lang in setOf("html", "htm", "svg") ||
                    code.contains("<html", ignoreCase = true) ||
                    code.contains("<svg", ignoreCase = true) ||
                    code.contains("<!doctype html", ignoreCase = true)
                out.add(
                    ExtractedArtifact(
                        id = "art_${idx}_${code.hashCode()}",
                        title = "${lang.uppercase(Locale.ROOT)} Snippet #${idx + 1}",
                        language = lang,
                        code = code,
                        isPreviewableHtml = previewable
                    )
                )
            }
        }
        return out
    }

    fun buildPreviewHtml(code: String): String {
        val trimmed = code.trim()
        return if (trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<!doctype", ignoreCase = true)) {
            trimmed
        } else {
            """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <style>
                body { margin: 16px; background: #0D1220; color: #F1F5F9; font-family: sans-serif; }
                svg { max-width: 100%; height: auto; }
              </style>
            </head>
            <body>$trimmed</body>
            </html>
            """.trimIndent()
        }
    }
}

// --- 3. MEMORY HYGIENE CLASSIFIER ---
object MemoryHygieneClassifier {
    private val EXPLICIT_RE = Regex("(?i)\\b(remember|yaad rakh|don't forget|save this|note that)\\b")
    private val PROFILE_RE = Regex("(?i)\\b(my name is|mera naam|i am a|i work as|i live in|my goal|my budget|my birthday|allerg)\\b")
    private val PREF_RE = Regex("(?i)\\b(i prefer|always use|never use|favorite|pasand|reply in|tone)\\b")
    private val PROJECT_RE = Regex("(?i)\\b(project|app|channel|startup|exam|deadline|stack|api|repo|kairo)\\b")
    private val TRASH_RE = Regex("(?i)^\\s*(hi|hello|hey|ok|okay|thanks|thank you|bye|lol|hmm|nice|cool|good morning|good night)[!.\\s]*$")

    fun classify(title: String, body: String): MemoryHygieneVerdict {
        val full = "$title $body".trim()
        if (full.length < 8 || TRASH_RE.matches(full)) {
            return MemoryHygieneVerdict(false, "Noise", "Too short or casual greeting — skip saving to memory.")
        }
        return when {
            EXPLICIT_RE.containsMatchIn(full) -> MemoryHygieneVerdict(true, "Explicit", "Marked as intentional long-term memory.")
            PROFILE_RE.containsMatchIn(full) -> MemoryHygieneVerdict(true, "Profile", "Durable personal fact worth remembering.")
            PREF_RE.containsMatchIn(full) -> MemoryHygieneVerdict(true, "Preference", "Stable user preference for better responses.")
            PROJECT_RE.containsMatchIn(full) -> MemoryHygieneVerdict(true, "Project", "Ongoing work/project context.")
            full.length >= 24 -> MemoryHygieneVerdict(true, "Note", "Informative reusable snippet.")
            else -> MemoryHygieneVerdict(false, "Brief", "Consider adding more context so it stays useful.")
        }
    }
}

// --- 4. SAFE HTTPS URL ANALYZER ---
object SafeUrlAnalyzer {
    private val BLOCKED_HOSTS = setOf("localhost", "metadata.google.internal", "0.0.0.0", "169.254.169.254")
    private val fastModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_TEXT_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                maxOutputTokens = 1600
            }
        )
    }

    private fun validateSafeHttpsUrl(rawUrl: String): URL {
        val normalized = rawUrl.trim().let {
            if (it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)) it
            else "https://$it"
        }
        val url = URL(normalized)
        require(url.protocol.equals("https", ignoreCase = true)) { "Only HTTPS URLs are allowed for safety." }
        val host = url.host.lowercase(Locale.ROOT)
        require(host.isNotBlank() && host !in BLOCKED_HOSTS && !host.endsWith(".local")) {
            "Blocked internal or unsafe hostname."
        }
        val addrs = runCatching { InetAddress.getAllByName(host) }.getOrNull().orEmpty()
        for (addr in addrs) {
            require(!addr.isLoopbackAddress && !addr.isSiteLocalAddress && !addr.isLinkLocalAddress && !addr.isAnyLocalAddress) {
                "Private or loopback network addresses are blocked."
            }
        }
        return url
    }

    suspend fun analyze(rawUrl: String, goal: String): UrlAnalysisResult {
        val (safeUrl, title, snippet) = withContext(Dispatchers.IO) {
            val url = validateSafeHttpsUrl(rawUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "KairoMobile/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                error("HTTP $code returned by server.")
            }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(4096)
                var total = 0
                while (total < 200_000) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
            }
            conn.disconnect()
            val html = out.toString("UTF-8")
            val pageTitle = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()
                ?: url.host
            val cleanText = html
                .replace(Regex("(?is)<(script|style|noscript)[^>]*>.*?</\\1>"), " ")
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(4500)
            Triple(url.toString(), pageTitle, cleanText)
        }

        val prompt = """
            Analyze this web page for the user:
            URL: $safeUrl
            Title: $title
            Goal: ${goal.ifBlank { "Summarize key takeaways, trustworthiness clues, and next actions." }}
            Extracted Visible Text:
            $snippet

            Output:
            1. 2-line summary
            2. 3 key takeaways
            3. Quick safety/trust note
            4. Suggested next action
        """.trimIndent()
        val summary = withTimeout(30_000L) {
            val sb = StringBuilder()
            fastModel.generateContentStream(prompt).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString().trim()
        }
        return UrlAnalysisResult(url = safeUrl, title = title, summary = summary)
    }
}

// --- 5. DOCUMENT / PDF RAG READER (Zero-Permission SAF) ---
object DocumentRagHelper {
    private val ragModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_TEXT_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                maxOutputTokens = 2048
            }
        )
    }

    suspend fun loadDocument(context: Context, uri: Uri): KnowledgeDoc = withContext(Dispatchers.IO) {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull().orEmpty().ifBlank { "Imported Document" }

        val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
        val isPdf = mime.contains("pdf") || name.lowercase(Locale.ROOT).endsWith(".pdf")
        if (!isPdf) {
            val text = context.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader().readText()
            }.orEmpty().trim().take(25_000)
            return@withContext KnowledgeDoc(
                id = "doc_${UUID.randomUUID().toString().take(8)}",
                title = name,
                sourceType = "TEXT",
                pageCount = 1,
                charCount = text.length,
                textContent = text
            )
        }

        var pages = 1
        var preview: Bitmap? = null
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pages = renderer.pageCount.coerceAtLeast(1)
                    renderer.openPage(0).use { page ->
                        val w = page.width.coerceIn(720, 1200)
                        val h = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * w).toInt().coerceIn(720, 1600)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        preview = bmp
                    }
                }
            }
        }
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
        val ascii = String(rawBytes, Charsets.ISO_8859_1)
        val textSnippets = Regex("\\(([^()]{3,120})\\)").findAll(ascii)
            .map { it.groupValues[1].replace(Regex("[^\\x20-\\x7E]"), " ").trim() }
            .filter { it.length >= 4 && it.any(Char::isLetter) }
            .take(180)
            .joinToString(" ")
            .take(12_000)

        KnowledgeDoc(
            id = "pdf_${UUID.randomUUID().toString().take(8)}",
            title = name,
            sourceType = "PDF",
            pageCount = pages,
            charCount = textSnippets.length,
            textContent = textSnippets,
            firstPagePreview = preview
        )
    }

    suspend fun askDocument(doc: KnowledgeDoc, question: String): String {
        val outbound = content("user") {
            if (doc.firstPagePreview != null && doc.sourceType == "PDF") {
                image(doc.firstPagePreview)
            }
            text(
                """
                Answer the user's question based strictly on this document.
                Document: ${doc.title} (${doc.sourceType}, ${doc.pageCount} page(s))
                Extracted Text:
                ${doc.textContent.take(9000).ifBlank { "(Use the attached page image to read the content.)" }}

                Question: $question
                """.trimIndent()
            )
        }
        return withTimeout(35_000L) {
            val sb = StringBuilder()
            ragModel.generateContentStream(outbound).collect { chunk -> sb.append(chunk.text.orEmpty()) }
            sb.toString().trim()
        }
    }
}

// --- 6. MEDIA DJ REMOTE CONTROLLER (Zero Permissions) ---
object MediaDjHelper {
    enum class Cmd { PLAY_PAUSE, NEXT, PREVIOUS, VOL_UP, VOL_DOWN, MUTE }

    fun send(context: Context, cmd: Cmd): FastPathOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return FastPathOutcome(false, "Audio unavailable", "AudioManager not available.")
        return runCatching {
            when (cmd) {
                Cmd.PLAY_PAUSE -> dispatchKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Play / Pause toggled")
                Cmd.NEXT -> dispatchKey(am, KeyEvent.KEYCODE_MEDIA_NEXT, "Skipped to next track")
                Cmd.PREVIOUS -> dispatchKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous track requested")
                Cmd.VOL_UP -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    FastPathOutcome(true, "Volume Up", "Media volume increased.")
                }
                Cmd.VOL_DOWN -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    FastPathOutcome(true, "Volume Down", "Media volume decreased.")
                }
                Cmd.MUTE -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                    FastPathOutcome(true, "Mute Toggled", "Media mute state toggled.")
                }
            }
        }.getOrElse {
            FastPathOutcome(false, "Control failed", it.localizedMessage ?: "Unable to control media.")
        }
    }

    private fun dispatchKey(am: AudioManager, keyCode: Int, label: String): FastPathOutcome {
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now + 15L, KeyEvent.ACTION_UP, keyCode, 0))
        return FastPathOutcome(true, "Media DJ", label)
    }
}

// --- 7. NATIVE BIOMETRIC / PIN LOCK HELPER ---
object BiometricLockHelper {
    fun isDeviceSecured(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isDeviceSecure == true) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java) ?: return false
            return bm.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }
        return false
    }

    fun verify(
        activity: Activity,
        title: String = "Unlock Kairo Private Hub",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (!isDeviceSecured(activity)) {
            onSuccess()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val prompt = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle("Verify Fingerprint, Face, or Phone PIN")
                    .setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    .build()
                prompt.authenticate(
                    CancellationSignal(),
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            onError(errString?.toString() ?: "Verification cancelled.")
                        }
                    }
                )
            }.onFailure {
                onError(it.localizedMessage ?: "Biometric prompt unavailable.")
            }
        } else {
            onSuccess()
        }
    }
}

// --- 8. REAL PDF REPORT EXPORTER (MediaStore Downloads — Zero Permissions on API 29+) ---
object PdfReportExporter {
    suspend fun exportToDownloads(context: Context, title: String, body: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 40f
            val titlePaint = Paint().apply { textSize = 18f; isFakeBoldText = true; color = Color.BLACK }
            val textPaint = Paint().apply { textSize = 11f; color = Color.DKGRAY }

            val wrapped = mutableListOf<String>()
            val maxChars = 78
            body.lines().forEach { line ->
                if (line.length <= maxChars) wrapped.add(line)
                else line.chunked(maxChars).forEach { wrapped.add(it) }
            }

            var pageNum = 1
            var lineIdx = 0
            while (lineIdx < wrapped.size || pageNum == 1) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                val c = page.canvas
                var y = 52f
                if (pageNum == 1) {
                    c.drawText(title.take(48), margin, y, titlePaint)
                    y += 28f
                }
                while (lineIdx < wrapped.size && y < pageHeight - 40f) {
                    c.drawText(wrapped[lineIdx], margin, y, textPaint)
                    y += 16f
                    lineIdx++
                }
                doc.finishPage(page)
                pageNum++
                if (pageNum > 8) break
            }

            val safeName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28).ifBlank { "Kairo_Report" }
            val filename = "${safeName}_${System.currentTimeMillis() % 10000}.pdf"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Kairo")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create PDF in Downloads.")
                context.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } else {
                val file = java.io.File(context.cacheDir, filename)
                file.outputStream().use { doc.writeTo(it) }
            }
            doc.close()
            "Exported PDF to Downloads/Kairo/$filename"
        }
    }
}

// --- 9. CALENDAR EVENT SHORTCUT & MEMORY INTENT ---
object HybridShortcuts {
    fun openCalendarDraft(context: Context, title: String, description: String): FastPathOutcome =
        runCatching {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title.take(80))
                putExtra(CalendarContract.Events.DESCRIPTION, description.take(400))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            FastPathOutcome(true, "Calendar Ready", "Save \"$title\" in your calendar app.")
        }.getOrElse {
            FastPathOutcome(false, "Calendar unavailable", "No calendar app found on device.")
        }

    fun extractMemoryIntent(input: String): Pair<String, String>? {
        val patterns = listOf(
            Regex("(?i)(?:yaad rakh|yaad rakhna|remember(?: that)?|save note)\\s+(.+)"),
            Regex("(?i)mera\\s+([a-zA-Z0-9\\s]{2,25})\\s+(?:hai|he)\\s+(.+)")
        )
        for (re in patterns) {
            val m = re.find(input.trim()) ?: continue
            return if (m.groupValues.size >= 3 && m.groupValues[2].isNotBlank()) {
                m.groupValues[1].trim().take(50) to m.groupValues[2].trim().take(500)
            } else {
                val body = m.groupValues[1].trim()
                val title = body.split(" ").take(4).joinToString(" ").take(50)
                title to body.take(500)
            }
        }
        return null
    }
}
