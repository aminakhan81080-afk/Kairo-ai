package com.example.hub

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.device.KairoAccessibilityService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

object HubDeviceHelper {

    fun readDiagnostics(context: Context): DeviceDiagnostics {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val healthCode = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
        val healthText = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Warm"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Low"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "High V"
            else -> "Normal"
        }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val usedRamMb = ((memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L)) / (1024L * 1024L)

        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeGb = stat?.let { (it.availableBlocksLong * it.blockSizeLong) / (1024f * 1024f * 1024f) } ?: 0f
        val totalGb = stat?.let { (it.blockCountLong * it.blockSizeLong) / (1024f * 1024f * 1024f) } ?: 0f

        return DeviceDiagnostics(
            batteryPercent = pct,
            isCharging = charging,
            batteryTempC = tempTenths / 10f,
            batteryVoltageMv = voltage,
            batteryHealth = healthText,
            ramUsedMb = usedRamMb,
            ramTotalMb = totalRamMb,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            androidVersion = "Android ${Build.VERSION.RELEASE}",
            deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        )
    }

    fun setTorchEnabled(context: Context, enabled: Boolean): Result<Boolean> = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val torchCameraId = cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: error("Flashlight hardware unavailable on this device.")
        cm.setTorchMode(torchCameraId, enabled)
        enabled
    }

    fun openSafeIntent(context: Context, action: String, label: String): FastPathOutcome {
        val intent = when (action) {
            "wifi" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "display" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "battery_settings" -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "dialer" -> Intent(Intent.ACTION_DIAL)
            "maps" -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=near+me"))
            "youtube" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
            "playstore" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store"))
            "whatsapp" -> packageLaunchOrUri(context, listOf("com.whatsapp", "com.whatsapp.w4b"), "https://wa.me/")
            "instagram" -> packageLaunchOrUri(context, listOf("com.instagram.android"), "https://www.instagram.com")
            "telegram" -> packageLaunchOrUri(context, listOf("org.telegram.messenger"), "https://t.me/")
            "spotify" -> packageLaunchOrUri(context, listOf("com.spotify.music"), "https://open.spotify.com")
            "gmail" -> packageLaunchOrUri(context, listOf("com.google.android.gm"), "mailto:")
            "chrome" -> packageLaunchOrUri(context, listOf("com.android.chrome"), "https://www.google.com")
            "messages" -> packageLaunchOrUri(context, listOf("com.google.android.apps.messaging"), "smsto:")
            "settings" -> Intent(Settings.ACTION_SETTINGS)
            "calculator" -> Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_CALCULATOR)
            }
            "calendar" -> Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_CALENDAR)
            }
            else -> Intent(Settings.ACTION_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        return runCatching {
            context.startActivity(intent)
            FastPathOutcome(true, "Opened $label", "Launched safely via Android Intent")
        }.getOrElse {
            FastPathOutcome(false, "$label unavailable", "No matching app found on this device.")
        }
    }

    fun runFastCommand(
        context: Context,
        rawInput: String,
        onTorchRequest: (Boolean) -> String,
        onExpenseParsed: (List<ExpenseEntry>) -> Unit
    ): FastPathOutcome {
        val text = rawInput.trim()
        if (text.isBlank()) return FastPathOutcome(false, "Empty command", "Type a quick command, math, or expense.")
        val lower = text.lowercase(Locale.ROOT)

        // 1. Torch controls
        if (Regex("\\b(torch|flash|flashlight|light)\\b").containsMatchIn(lower)) {
            val enable = !Regex("\\b(off|band|stop|close|disable)\\b").containsMatchIn(lower)
            val status = onTorchRequest(enable)
            return FastPathOutcome(true, if (enable) "Torch Command" else "Torch Off", status)
        }

        // 2. Time / Date / Battery diagnostics
        if (Regex("\\b(time|samay|baje)\\b").containsMatchIn(lower)) {
            val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return FastPathOutcome(true, "Current Time", now)
        }
        if (Regex("\\b(date|tarikh|today|aaj)\\b").containsMatchIn(lower)) {
            val today = SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(Date())
            return FastPathOutcome(true, "Today", today)
        }
        if (lower.contains("battery") || lower.contains("ram") || lower.contains("storage")) {
            val d = readDiagnostics(context)
            val ramPct = if (d.ramTotalMb > 0) ((d.ramUsedMb * 100) / d.ramTotalMb) else 0
            return FastPathOutcome(
                true,
                "Device Health",
                "Battery ${d.batteryPercent}% (${d.batteryTempC}°C) • RAM $ramPct% used • Free storage ${"%.1f".format(Locale.US, d.storageFreeGb)} GB"
            )
        }

        // 3. Offline Math & Unit Conversions
        evaluateOfflineMath(lower)?.let {
            return FastPathOutcome(true, "Instant Math", it)
        }
        evaluateUnitConversion(lower)?.let {
            return FastPathOutcome(true, "Unit Converter", it)
        }

        // 3.5 Accessibility global navigation & user-triggered screen commands
        val a11yAction = when {
            Regex("\\b(go home|home screen|ghar jao)\\b").containsMatchIn(lower) -> "Home" to AccessibilityService.GLOBAL_ACTION_HOME
            Regex("\\b(go back|peeche jao)\\b").containsMatchIn(lower) -> "Back" to AccessibilityService.GLOBAL_ACTION_BACK
            Regex("\\b(recents|recent apps|multitask)\\b").containsMatchIn(lower) -> "Recents" to AccessibilityService.GLOBAL_ACTION_RECENTS
            Regex("\\b(open notifications|notification shade|notifications panel)\\b").containsMatchIn(lower) -> "Notifications" to AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            Regex("\\b(quick settings)\\b").containsMatchIn(lower) -> "Quick Settings" to AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            else -> null
        }
        if (a11yAction != null) {
            val ok = KairoAccessibilityService.performSafeAction(a11yAction.second)
            return if (ok) {
                FastPathOutcome(true, "${a11yAction.first} Triggered", "Executed via Kairo Assistant Helper")
            } else {
                FastPathOutcome(false, "Accessibility Helper OFF", "Enable 'Kairo Assistant Helper' in Settings → Accessibility (Hub → Control).")
            }
        }

        // 3.52 Explicit Screen Read request ("screen pe kya hai", "read screen", "samne kya hai")
        if (Regex("(?i)\\b(read screen|what(?:'s| is) on (?:my |the )?screen|screen pe kya hai|screen dekh(?:o)?|samne kya hai|screen batao)\\b").containsMatchIn(lower)) {
            if (!KairoAccessibilityService.isConnected()) {
                return FastPathOutcome(
                    false,
                    "Accessibility Helper OFF",
                    "To let Kairo see visible labels on request, turn ON 'Kairo Assistant Helper' in Settings → Accessibility (Hub → Control)."
                )
            }
            val summary = KairoAccessibilityService.readVisibleScreenSummary()
                ?: "Active window could not be read right now."
            return FastPathOutcome(true, "Screen Read", summary)
        }

        // 3.54 Explicit Screen Scroll ("scroll down", "neeche scroll karo", "scroll up")
        if (Regex("(?i)\\b(scroll down|neeche scroll|niche scroll|swipe down)\\b").containsMatchIn(lower)) {
            val ok = KairoAccessibilityService.scrollScreen(forward = true)
            return if (ok) FastPathOutcome(true, "Scrolled Down", "Moved down on current screen.")
            else FastPathOutcome(false, "Scroll Unavailable", if (KairoAccessibilityService.isConnected()) "No scrollable list found here." else "Enable 'Kairo Assistant Helper' in Accessibility first.")
        }
        if (Regex("(?i)\\b(scroll up|upar scroll|swipe up)\\b").containsMatchIn(lower)) {
            val ok = KairoAccessibilityService.scrollScreen(forward = false)
            return if (ok) FastPathOutcome(true, "Scrolled Up", "Moved up on current screen.")
            else FastPathOutcome(false, "Scroll Unavailable", if (KairoAccessibilityService.isConnected()) "No scrollable list found here." else "Enable 'Kairo Assistant Helper' in Accessibility first.")
        }

        // 3.56 Explicit Type text into focused input ("type hello", "likho kal milte hain")
        parseTypeCommand(text)?.let { toType ->
            val ok = KairoAccessibilityService.typeIntoEditable(toType)
            return if (ok) FastPathOutcome(true, "Typed Text", "Entered \"$toType\" in active field.")
            else FastPathOutcome(false, "Type Failed", if (KairoAccessibilityService.isConnected()) "Tap an input box first so Kairo can type into it." else "Enable 'Kairo Assistant Helper' in Accessibility first.")
        }

        // 3.58 Explicit Tap / Click / Select visible label ("Begum pe tap karo", "click Send", "samne to Begum likha hai")
        parseScreenTapCommand(text)?.let { targetLabel ->
            val ok = KairoAccessibilityService.findAndClickText(targetLabel)
            if (ok) {
                return FastPathOutcome(true, "Tapped \"$targetLabel\"", "Clicked visible item '$targetLabel' on screen.")
            }
            if (!KairoAccessibilityService.isConnected()) {
                return FastPathOutcome(
                    false,
                    "Accessibility Helper OFF",
                    "I cannot see or tap '$targetLabel' until 'Kairo Assistant Helper' is turned ON in Settings → Accessibility (Hub → Control)."
                )
            }
            // If user mentioned a name like "samne to Begum likha hai" and tap didn't match, try opening their WhatsApp chat only on an unambiguous match.
            when (val res = lookupContactPhone(context, targetLabel)) {
                is ContactLookupResult.Found -> return launchWhatsAppMessage(context, res.match.displayName, "")
                is ContactLookupResult.Ambiguous -> return FastPathOutcome(
                    false,
                    "Multiple Contacts Found",
                    "Which '${targetLabel}'? Found: ${res.candidates.joinToString(", ") { it.displayName }}. Please say the full name."
                )
                ContactLookupResult.NotFound -> Unit
            }
            val visible = KairoAccessibilityService.readVisibleScreenSummary(14).orEmpty()
            return FastPathOutcome(
                false,
                "Label Not Visible",
                "Could not find '$targetLabel' on the current screen. $visible"
            )
        }

        // 3.6 WhatsApp message to contact by name or phone number (English & Hinglish, with or without body text)
        parseWhatsAppCommand(text)?.let { (target, message) ->
            return launchWhatsAppMessage(context, target, message)
        }

        // 3.7 Call / Dial contact by name or phone number
        parseCallCommand(text)?.let { target ->
            return launchDialContact(context, target)
        }

        // 3.8 SMS draft to contact by name or phone number
        parseSmsCommand(text)?.let { (target, message) ->
            return launchSmsDraft(context, target, message)
        }

        // 3.85 Instant deterministic Instagram profile router (e.g. "Instagram par Shah Rukh Khan ki profile open kar")
        KairoUniversalTaskEngine.tryFastInstagramProfile(context, text)?.let { return it }

        // 3.88 Instant deterministic cross-app search router (e.g. "Amazon pe earbuds search kar", "Flipkart pe phone dhund", "Zomato pe biryani")
        KairoUniversalTaskEngine.tryFastCrossAppSearch(context, text)?.let { return it }

        // 4. YouTube search intent
        if (lower.startsWith("youtube ") || lower.contains("yt search") || lower.contains("youtube pe")) {
            val query = text
                .replace(Regex("(?i)^(open\\s+)?youtube\\s*(pe|par|search)?\\s*"), "")
                .replace(Regex("(?i)\\b(chalao|lagao|search karo|play karo|dhundo)\\b"), "")
                .trim()
            if (query.isNotBlank()) {
                val uri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                return FastPathOutcome(true, "YouTube Search", "Opening results for \"$query\"")
            }
        }

        // 4.5 Spotify music search
        if (lower.startsWith("spotify ") || lower.contains("on spotify") || lower.contains("spotify pe")) {
            val query = text
                .replace(Regex("(?i)^(play|open|search)?\\s*spotify\\s*(pe|par)?\\s*"), "")
                .replace(Regex("(?i)\\b(on spotify|chalao|lagao|bajaao|play karo)\\b"), "")
                .trim()
            if (query.isNotBlank()) {
                val uri = Uri.parse("spotify:search:${Uri.encode(query)}")
                val ok = runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
                if (!ok) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/${Uri.encode(query)}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                return FastPathOutcome(true, "Spotify Search", "Searching \"$query\" on Spotify")
            }
        }

        // 4.6 Maps navigation / search
        if (lower.startsWith("maps ") || lower.startsWith("navigate to ") || lower.contains("rasta dikhao")) {
            val place = text
                .replace(Regex("(?i)^(maps|navigate to|route to)\\s*"), "")
                .replace(Regex("(?i)\\b(ka rasta dikhao|rasta dikhao|maps pe)\\b"), "")
                .trim()
            if (place.isNotBlank()) {
                val uri = Uri.parse("geo:0,0?q=${Uri.encode(place)}")
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                return FastPathOutcome(true, "Maps Search", "Opening route to \"$place\"")
            }
        }

        // 5. Alarm shortcut (e.g. "alarm 7:30" or "alarm 7 am")
        if (lower.contains("alarm")) {
            val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(lower)
            if (m != null) {
                var hour = m.groupValues[1].toIntOrNull() ?: 7
                val min = m.groupValues[2].toIntOrNull() ?: 0
                val ampm = m.groupValues[3]
                if (ampm == "pm" && hour in 1..11) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                    putExtra(AlarmClock.EXTRA_MINUTES, min.coerceIn(0, 59))
                    putExtra(AlarmClock.EXTRA_MESSAGE, "Kairo Alarm")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                return runCatching {
                    context.startActivity(intent)
                    FastPathOutcome(true, "Alarm Ready", "Opening clock for %02d:%02d".format(hour, min))
                }.getOrElse {
                    FastPathOutcome(false, "Clock unavailable", "Open your Clock app directly to set alarm.")
                }
            }
        }

        // 6. Simple single-app/settings launch ONLY (compound tasks like "Instagram par Shah Rukh Khan ki profile open kar" go to KairoUniversalTaskEngine!)
        val isCompoundTask = Regex(
            "(?i)\\b(profile|account|page|search|dhund|dhoond|find|order|book|send|bhej|bhejo|msg|message|video|song|gaana|reel|post|story|status|settings?\\s+me|pe|par|mein|me|se|ki|ka|ke|ko|about|for)\\b"
        ).containsMatchIn(lower)
        val appMap = listOf(
            "wifi" to ("wifi" to "Wi-Fi Settings"),
            "bluetooth" to ("bluetooth" to "Bluetooth Settings"),
            "display" to ("display" to "Display Settings"),
            "sound" to ("sound" to "Sound Settings"),
            "settings" to ("settings" to "Settings"),
            "camera" to ("camera" to "Camera"),
            "maps" to ("maps" to "Maps"),
            "youtube" to ("youtube" to "YouTube"),
            "whatsapp" to ("whatsapp" to "WhatsApp"),
            "instagram" to ("instagram" to "Instagram"),
            "telegram" to ("telegram" to "Telegram"),
            "spotify" to ("spotify" to "Spotify"),
            "gmail" to ("gmail" to "Gmail"),
            "chrome" to ("chrome" to "Chrome"),
            "messages" to ("messages" to "Messages"),
            "dialer" to ("dialer" to "Dialer"),
            "calculator" to ("calculator" to "Calculator"),
            "calendar" to ("calendar" to "Calendar"),
            "play store" to ("playstore" to "Play Store")
        )
        if (!isCompoundTask) {
            for ((kw, pair) in appMap) {
                if (lower.contains(kw)) {
                    return openSafeIntent(context, pair.first, pair.second)
                }
            }
        }

        // 7. Quick expense logging (e.g., "chai 40, uber 180")
        val parsedExpenses = ExpenseParser.parseQuickText(text)
        if (parsedExpenses.isNotEmpty()) {
            onExpenseParsed(parsedExpenses)
            val total = parsedExpenses.sumOf { it.amount }.toInt()
            return FastPathOutcome(
                true,
                "Logged ${parsedExpenses.size} Expense(s)",
                "Added ₹$total — " + parsedExpenses.joinToString(", ") { "${it.merchant} ₹${it.amount.toInt()}" }
            )
        }

        return FastPathOutcome(
            false,
            "No local match",
            "Try: \"torch on\", \"open wifi\", \"alarm 7:30 am\", \"15% of 2400\", \"5 km to miles\", or \"chai 40, uber 180\"."
        )
    }

    fun evaluateOfflineMath(input: String): String? {
        val pctOf = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:%|percent|pratishat)\\s*(?:of|ka)\\s*(\\d+(?:\\.\\d+)?)").find(input)
        if (pctOf != null) {
            val p = pctOf.groupValues[1].toDoubleOrNull() ?: return null
            val total = pctOf.groupValues[2].toDoubleOrNull() ?: return null
            return "${formatNum(p)}% of ${formatNum(total)} = ${formatNum((p / 100.0) * total)}"
        }
        val kaPct = Regex("(\\d+(?:\\.\\d+)?)\\s*ka\\s*(\\d+(?:\\.\\d+)?)\\s*(?:%|percent|pratishat)").find(input)
        if (kaPct != null) {
            val total = kaPct.groupValues[1].toDoubleOrNull() ?: return null
            val p = kaPct.groupValues[2].toDoubleOrNull() ?: return null
            return "${formatNum(total)} ka ${formatNum(p)}% = ${formatNum((p / 100.0) * total)}"
        }
        val sqrtMatch = Regex("(?:sqrt|square root|vargmul)\\s*(?:of|ka)?\\s*(\\d+(?:\\.\\d+)?)").find(input)
        if (sqrtMatch != null) {
            val v = sqrtMatch.groupValues[1].toDoubleOrNull() ?: return null
            if (v >= 0.0) return "√${formatNum(v)} = ${formatNum(sqrt(v))}"
        }
        val normalized = input
            .replace(Regex("\\b(plus|jod)\\b"), "+")
            .replace(Regex("\\b(minus|ghata)\\b"), "-")
            .replace(Regex("\\b(into|multiply|guna|times)\\b"), "*")
            .replace(Regex("\\b(divide|bhag)\\b"), "/")
            .replace("×", "*").replace("÷", "/")
        val m = Regex("(-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/])\\s*(-?\\d+(?:\\.\\d+)?)").find(normalized) ?: return null
        val a = m.groupValues[1].toDoubleOrNull() ?: return null
        val op = m.groupValues[2]
        val b = m.groupValues[3].toDoubleOrNull() ?: return null
        val res = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> if (b != 0.0) a / b else return "Cannot divide by zero"
            else -> return null
        }
        return "${formatNum(a)} $op ${formatNum(b)} = ${formatNum(res)}"
    }

    fun evaluateUnitConversion(input: String): String? {
        val m = Regex("(\\d+(?:\\.\\d+)?)\\s*(km|kilometer|kilometers|miles|mile|kg|kilogram|lbs|pound|pounds|cm|inch|inches|ft|feet|foot|gb|mb|c|celsius|f|fahrenheit)\\s*(?:to|in|me|mein)\\s*(km|kilometer|kilometers|miles|mile|kg|kilogram|lbs|pound|pounds|cm|inch|inches|ft|feet|foot|gb|mb|c|celsius|f|fahrenheit)").find(input)
            ?: return null
        val v = m.groupValues[1].toDoubleOrNull() ?: return null
        val from = normUnit(m.groupValues[2])
        val to = normUnit(m.groupValues[3])
        val out = when (from to to) {
            "km" to "miles" -> v * 0.621371
            "miles" to "km" -> v * 1.60934
            "kg" to "lbs" -> v * 2.20462
            "lbs" to "kg" -> v / 2.20462
            "cm" to "inch" -> v / 2.54
            "inch" to "cm" -> v * 2.54
            "ft" to "cm" -> v * 30.48
            "cm" to "ft" -> v / 30.48
            "gb" to "mb" -> v * 1024.0
            "mb" to "gb" -> v / 1024.0
            "c" to "f" -> (v * 9.0 / 5.0) + 32.0
            "f" to "c" -> (v - 32.0) * 5.0 / 9.0
            else -> return null
        }
        return "${formatNum(v)} $from = ${formatNum(out)} $to"
    }

    private fun normUnit(raw: String) = when (raw.lowercase(Locale.ROOT)) {
        "kilometer", "kilometers" -> "km"
        "mile" -> "miles"
        "kilogram" -> "kg"
        "pound", "pounds" -> "lbs"
        "inches" -> "inch"
        "feet", "foot" -> "ft"
        "celsius" -> "c"
        "fahrenheit" -> "f"
        else -> raw.lowercase(Locale.ROOT)
    }

    private fun packageLaunchOrUri(context: Context, packages: List<String>, fallbackUrl: String): Intent {
        for (pkg in packages) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) return launch
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl))
    }

    private data class ContactMatch(val displayName: String, val phone: String)

    private sealed class ContactLookupResult {
        data class Found(val match: ContactMatch) : ContactLookupResult()
        data class Ambiguous(val candidates: List<ContactMatch>) : ContactLookupResult()
        data object NotFound : ContactLookupResult()
    }

    private fun cleanInput(raw: String): String =
        raw.trim().trimEnd('.', ',', '!', '?', '।').trim()

    private fun parseTypeCommand(raw: String): String? {
        val cleaned = cleanInput(raw)
        val rx = Regex("(?i)^(?:type|likho|enter\\s+text)\\s+(.+)$")
        val m = rx.find(cleaned) ?: return null
        val txt = m.groupValues[1].trim()
        return txt.ifBlank { null }
    }

    private fun parseScreenTapCommand(raw: String): String? {
        val cleaned = cleanInput(raw)
        val patterns = listOf(
            Regex("(?i)^(?:tap|click|press|select|open\\s+on\\s+screen)\\s+(?:on\\s+)?['\"]?([^'\"]{2,32})['\"]?$"),
            Regex("(?i)^['\"]?([^'\"]{2,32})['\"]?\\s+(?:pe|par|ko)\\s+(?:tap|click|select|touch|press|dabao|daba\\s+do)(?:\\s+karo|\\s+kar\\s+do)?$"),
            Regex("(?i)^samne\\s+(?:to\\s+|toh\\s+)?['\"]?([a-zA-Z0-9\\u0900-\\u097F\\s]{2,28})['\"]?\\s+(?:likha|dikh|aa\\s+raha|hai)\\s*(?:hai)?$")
        )
        val blocked = setOf("screen", "home", "back", "recents", "whatsapp", "instagram", "youtube", "settings")
        for (rx in patterns) {
            val m = rx.find(cleaned) ?: continue
            val label = m.groupValues[1].trim()
            if (label.isNotBlank() && label.lowercase(Locale.ROOT) !in blocked) {
                return label
            }
        }
        return null
    }

    private fun stripLeadingFillers(raw: String): String {
        var s = cleanInput(raw)
        val fillerRx = Regex("(?i)^(?:hey\\s+kairo|ok\\s+kairo|kairo|please|plz|zara|jra|abhi|turant|ek\\s+kaam\\s+kar(?:o)?|sun(?:o)?|oy(?:e)?)\\s+")
        repeat(3) {
            val next = s.replace(fillerRx, "").trim()
            if (next == s) return@repeat
            s = next
        }
        return s
    }

    private fun parseWhatsAppCommand(raw: String): Pair<String, String>? {
        val cleaned = stripLeadingFillers(raw)
            .replace(Regex("(?i)^(whatsapp\\s+(?:pe|par|mein|me))\\s+(?:ja\\s*ke|jake|jao\\s+aur)\\s+"), "$1 ")
        val blockedTargets = setOf(
            "open", "kholo", "start", "search", "status", "call", "video",
            "mera", "mere", "meri", "koi", "ek", "usko", "isko", "use", "unhe",
            "ja", "jake", "jao", "kar", "karo", "bhej", "bhejo", "msg", "message", "whatsapp"
        )
        // 1. Explicit "<name> ko (whatsapp pe) message/msg karo/bhejo <body>" — supports multi-word names like "Rahul Sharma"
        val withBodyPatterns = listOf(
            Regex("(?i)^whatsapp\\s+(?:pe|par|mein|me|to)?\\s*(.+?)\\s+ko\\s+(?:message|msg|text)\\s+(?:karo|bhejo|send|kar\\s+do|bhej\\s+do)\\s*[:,]?\\s*(.+)$"),
            Regex("(?i)^whatsapp\\s+(?:pe|par|mein|me|to)?\\s*(.+?)\\s+ko\\s+(?:likh(?:o)?|bol(?:o)?)\\s*[:,]?\\s*(.+)$"),
            Regex("(?i)^whatsapp\\s+(?:pe|par|mein|me|to)?\\s*(.+?)\\s+ko\\s+(.+)$"),
            Regex("(?i)^(?:message|msg|send\\s+(?:a\\s+)?(?:whatsapp\\s+)?message\\s+to|text)\\s+(.+?)\\s+(?:on\\s+whatsapp|whatsapp\\s+(?:pe|par))\\s*[:,]?\\s*(.+)$"),
            Regex("(?i)^(.+?)\\s+ko\\s+(?:whatsapp\\s+(?:pe|par)?\\s*)?(?:message|msg)\\s+(?:karo|bhejo|kar\\s+do|bhej\\s+do|send\\s+karo)\\s*[:,]?\\s*(.+)$"),
            Regex("(?i)^(.+?)\\s+ko\\s+whatsapp\\s+(?:pe|par)\\s+(?:ye\\s+)?(?:bhejo|bhej\\s+do|send\\s+karo|karo|kar\\s+do)\\s*[:,]?\\s*(.+)$")
        )
        for (rx in withBodyPatterns) {
            val m = rx.find(cleaned) ?: continue
            val target = m.groupValues[1]
                .replace(Regex("(?i)^(?:mere\\s+|mera\\s+|meri\\s+|my\\s+)"), "")
                .trim()
            val msg = m.groupValues[2]
                .replace(Regex("(?i)\\s+(?:bhejo|bhej\\s+do|send\\s+karo|karo|kar\\s+do|message\\s+karo|msg\\s+karo)$"), "")
                .trim()
            val lowerTarget = target.lowercase(Locale.ROOT)
            if (target.length in 2..36 && msg.isNotBlank() && lowerTarget !in blockedTargets && !lowerTarget.startsWith("whatsapp")) {
                return target to msg
            }
        }
        // 2. Match commands WITHOUT a message body yet (e.g. "Begum ko message karo", "Rahul Sharma ko whatsapp karo")
        val openChatPatterns = listOf(
            Regex("(?i)^(.+?)\\s+ko\\s+(?:whatsapp\\s+(?:pe|par)?\\s*)?(?:message|msg|whatsapp)(?:\\s+karo|\\s+kar\\s+do|\\s+bhejo|\\s+send\\s+karo|\\s+open\\s+karo)?$"),
            Regex("(?i)^(?:message|msg|whatsapp|chat\\s+with|send\\s+message\\s+to)\\s+(?:on\\s+whatsapp\\s+)?(.+?)(?:\\s+on\\s+whatsapp|\\s+whatsapp\\s+(?:pe|par))?$")
        )
        for (rx in openChatPatterns) {
            val m = rx.find(cleaned) ?: continue
            val target = m.groupValues[1]
                .replace(Regex("(?i)^(?:mere\\s+|mera\\s+|meri\\s+|my\\s+)"), "")
                .trim()
            val lowerTarget = target.lowercase(Locale.ROOT)
            if (target.length in 2..36 && lowerTarget !in blockedTargets && !lowerTarget.contains(" ko ")) {
                return target to ""
            }
        }
        return null
    }

    private fun parseCallCommand(raw: String): String? {
        val cleaned = stripLeadingFillers(raw)
        val patterns = listOf(
            Regex("(?i)^(?:call|dial|phone\\s+laga(?:o)?)\\s+([\\p{L}0-9+\\s]{2,32})$"),
            Regex("(?i)^([\\p{L}0-9+\\s]{2,32})\\s+ko\\s+(?:call|phone)\\s*(?:karo|lagao|laga do|kar do)?$")
        )
        for (rx in patterns) {
            val m = rx.find(cleaned) ?: continue
            val target = m.groupValues[1].trim()
            if (target.isNotBlank()) return target
        }
        return null
    }

    private fun parseSmsCommand(raw: String): Pair<String, String>? {
        val cleaned = stripLeadingFillers(raw)
        val m = Regex("(?i)^(?:sms|text)\\s+([\\p{L}0-9+._\\-]{2,28})\\s+(.+)$").find(cleaned) ?: return null
        val target = m.groupValues[1].trim()
        val body = m.groupValues[2].trim()
        return if (target.isNotBlank() && body.isNotBlank()) target to body else null
    }

    private fun launchWhatsAppMessage(context: Context, target: String, message: String): FastPathOutcome {
        val digitsOnly = target.filter { it.isDigit() }
        val lookupResult = if (digitsOnly.length >= 10) {
            ContactLookupResult.Found(ContactMatch(target, normalizePhoneForWa(target)))
        } else {
            when (val res = lookupContactPhone(context, target)) {
                is ContactLookupResult.Found -> ContactLookupResult.Found(
                    res.match.copy(phone = normalizePhoneForWa(res.match.phone))
                )
                else -> res
            }
        }

        if (lookupResult is ContactLookupResult.Ambiguous) {
            val options = lookupResult.candidates.joinToString(", ") { it.displayName }
            return FastPathOutcome(
                false,
                "Multiple Contacts Found",
                "Galat insaan ko message na jaaye isliye auto-open nahi kiya. Kaunsa '$target'? Matches: $options. Pura naam bolo."
            )
        }

        if (lookupResult is ContactLookupResult.Found && lookupResult.match.phone.isNotBlank()) {
            val contact = lookupResult.match
            val encodedText = if (message.isNotBlank()) "&text=${Uri.encode(message)}" else ""
            val url = "https://api.whatsapp.com/send?phone=${contact.phone}$encodedText"
            val launchedPkg = listOf("com.whatsapp", "com.whatsapp.w4b", null).firstOrNull { pkg ->
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        if (pkg != null) setPackage(pkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.isSuccess
            }
            val ok = launchedPkg != null || runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            return if (ok) {
                val info = if (message.isNotBlank()) {
                    "Opened ${contact.displayName}'s WhatsApp chat with \"$message\" (tap Send)."
                } else {
                    "Opened ${contact.displayName}'s WhatsApp chat directly!"
                }
                FastPathOutcome(true, "WhatsApp → ${contact.displayName}", info)
            } else {
                FastPathOutcome(false, "WhatsApp unavailable", "WhatsApp app not found on this device.")
            }
        }

        // Rescue #1: Only tap on screen if the exact name / whole word matches a short visible label (never a chat preview sentence!)
        if (KairoAccessibilityService.isConnected() &&
            KairoAccessibilityService.findAndClickText(target, exactOrWholeWordOnly = true)
        ) {
            if (message.isNotBlank()) {
                runCatching { KairoAccessibilityService.typeIntoEditable(message) }
            }
            return FastPathOutcome(
                true,
                "Tapped $target on Screen",
                "Found exact label '$target' on your current screen and opened their chat."
            )
        }

        // Rescue #2: Open WhatsApp manual picker (NEVER guess a wrong person's chat!)
        val hasContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val opened = if (message.isNotBlank()) {
            runCatching {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.isSuccess
        } else {
            val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
            launch != null && runCatching {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
            }.isSuccess
        }
        val hint = when {
            !hasContacts -> "Opened WhatsApp picker. Grant Contacts permission in Hub → Control so Kairo can match '$target' accurately."
            else -> "Exact contact '$target' phonebook mein nahi mila — galat insaan ko message na jaaye isliye kisi aur ka chat nahi khola. WhatsApp picker mein '$target' select karein."
        }
        return FastPathOutcome(opened, "WhatsApp Picker", hint)
    }

    private fun launchDialContact(context: Context, target: String): FastPathOutcome {
        val digits = target.filter { it.isDigit() || it == '+' }
        val lookup = if (digits.length >= 7) {
            ContactLookupResult.Found(ContactMatch(target, digits))
        } else {
            lookupContactPhone(context, target)
        }
        if (lookup is ContactLookupResult.Ambiguous) {
            val options = lookup.candidates.joinToString(", ") { it.displayName }
            return FastPathOutcome(
                false,
                "Multiple Contacts Found",
                "Multiple matches for '$target': $options. Please say the full name before calling."
            )
        }
        val contact = (lookup as? ContactLookupResult.Found)?.match
        val uri = if (contact != null) Uri.parse("tel:${contact.phone}") else Uri.parse("tel:")
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        val detail = when {
            contact != null -> "Dialer opened for ${contact.displayName} (${contact.phone})"
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ->
                "Opened dialer — grant Contacts permission in Hub → Control to dial '$target' by name."
            else -> "Opened dialer — exact contact '$target' not found."
        }
        return FastPathOutcome(ok, "Call ${contact?.displayName ?: target}", detail)
    }

    private fun launchSmsDraft(context: Context, target: String, body: String): FastPathOutcome {
        val digits = target.filter { it.isDigit() || it == '+' }
        val lookup = if (digits.length >= 7) {
            ContactLookupResult.Found(ContactMatch(target, digits))
        } else {
            lookupContactPhone(context, target)
        }
        if (lookup is ContactLookupResult.Ambiguous) {
            val options = lookup.candidates.joinToString(", ") { it.displayName }
            return FastPathOutcome(
                false,
                "Multiple Contacts Found",
                "Multiple matches for '$target': $options. Please say the full name before texting."
            )
        }
        val contact = (lookup as? ContactLookupResult.Found)?.match
        val phone = contact?.phone.orEmpty()
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        return FastPathOutcome(
            ok,
            "SMS Draft → ${contact?.displayName ?: target}",
            if (ok) "Opened Messages with \"$body\"" else "Messages app unavailable."
        )
    }

    /**
     * Strict, ambiguity-safe Android Phonebook matcher.
     * Prevents messaging the wrong person:
     * - No single-letter initial prefix traps (e.g. "Amit" never matches "A. Verma").
     * - No careless substring or consonant-skeleton matches (e.g. "Ali" never matches "Salim").
     * - Deduplicates by normalized phone digits so dual-saved contacts don't trigger false ambiguity.
     * - Returns Ambiguous when multiple distinct contacts tie at the highest confidence score.
     */
    private fun lookupContactPhone(context: Context, queryName: String): ContactLookupResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return ContactLookupResult.NotFound
        }
        val cleanQuery = queryName.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanQuery.length < 2) return ContactLookupResult.NotFound
        val compactQuery = cleanQuery.replace(" ", "")
        val queryTokens = cleanQuery.split(" ").filter { it.isNotBlank() }

        return runCatching {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            // Keep best score per normalized phone number so duplicates collapse cleanly.
            val scoredByPhone = linkedMapOf<String, Pair<Int, ContactMatch>>()

            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val rawName = cursor.getString(0)?.trim().orEmpty()
                    val rawNumber = cursor.getString(1)?.trim().orEmpty()
                    if (rawName.isBlank() || rawNumber.isBlank()) continue

                    val phoneKey = rawNumber.filter { it.isDigit() }.takeLast(10)
                    if (phoneKey.length < 6) continue

                    val normName = rawName.lowercase(Locale.ROOT)
                        .replace(Regex("[^\\p{L}0-9\\s]"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    if (normName.isBlank()) continue
                    val compactName = normName.replace(" ", "")
                    val nameTokens = normName.split(" ").filter { it.isNotBlank() }

                    val score = scoreContactName(cleanQuery, compactQuery, queryTokens, normName, compactName, nameTokens)
                    if (score < 78) continue

                    val existing = scoredByPhone[phoneKey]
                    if (existing == null || score > existing.first) {
                        scoredByPhone[phoneKey] = score to ContactMatch(rawName, rawNumber)
                    }
                }
            }

            if (scoredByPhone.isEmpty()) return@runCatching ContactLookupResult.NotFound
            val maxScore = scoredByPhone.values.maxOf { it.first }
            val topMatches = scoredByPhone.values
                .filter { it.first == maxScore }
                .map { it.second }
                .distinctBy { it.phone.filter { c -> c.isDigit() }.takeLast(10) }

            if (topMatches.size == 1) {
                ContactLookupResult.Found(topMatches.first())
            } else {
                ContactLookupResult.Ambiguous(topMatches.take(5))
            }
        }.getOrDefault(ContactLookupResult.NotFound)
    }

    private fun scoreContactName(
        cleanQuery: String,
        compactQuery: String,
        queryTokens: List<String>,
        normName: String,
        compactName: String,
        nameTokens: List<String>
    ): Int {
        // 1. Exact full display name match (ignoring emojis, case, extra spaces)
        if (normName == cleanQuery || compactName == compactQuery) return 100

        // 2. Exact full-word / multi-word token match (e.g. "Rahul Sharma" matches "Rahul Sharma Ji")
        if (queryTokens.all { qt -> qt.length >= 2 && nameTokens.any { it == qt } }) {
            return if (nameTokens.firstOrNull() == queryTokens.firstOrNull()) 94 else 90
        }

        // 3. Tight whole-word spelling tolerance (edit distance == 1 ONLY for 4+ char words, e.g. Begam <-> Begum)
        if (queryTokens.size == 1 && cleanQuery.length >= 4) {
            val hasTightWordMatch = nameTokens.any { token ->
                token.length >= 4 &&
                    kotlin.math.abs(token.length - cleanQuery.length) <= 1 &&
                    levenshtein(token, cleanQuery) == 1
            }
            if (hasTightWordMatch) return 84
            // Full compact comparison (e.g. "rahulshrma" vs "rahulsharma")
            if (compactName.length >= 4 &&
                kotlin.math.abs(compactName.length - compactQuery.length) <= 1 &&
                levenshtein(compactName, compactQuery) == 1
            ) {
                return 84
            }
        }

        // 4. Whole-word prefix match ONLY when query is 4+ chars (e.g. "abhi" -> "abhishek", never "a" -> "amit")
        if (queryTokens.size == 1 && cleanQuery.length >= 4 &&
            nameTokens.any { it.startsWith(cleanQuery) }
        ) {
            return 78
        }

        return 0
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        val prev = IntArray(n + 1) { it }
        val curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            for (j in 0..n) prev[j] = curr[j]
        }
        return prev[n]
    }

    private fun normalizePhoneForWa(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 10 -> "91$digits"
            digits.startsWith("0") && digits.length == 11 -> "91${digits.drop(1)}"
            else -> digits
        }
    }

    private fun formatNum(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString()
        else String.format(Locale.US, "%.2f", value)
}

object ExpenseParser {

    fun parseQuickText(input: String): List<ExpenseEntry> {
        val parts = input.split(Regex("[,;\\n]+")).map { it.trim() }.filter { it.isNotBlank() }
        val results = mutableListOf<ExpenseEntry>()
        val pairRegex = Regex("^([a-zA-Z0-9 &\\-]{2,28})\\s+(?:rs\\.?|inr|₹)?\\s*(\\d+(?:\\.\\d{1,2})?)$", RegexOption.IGNORE_CASE)
        val revRegex = Regex("^(?:rs\\.?|inr|₹)?\\s*(\\d+(?:\\.\\d{1,2})?)\\s+([a-zA-Z0-9 &\\-]{2,28})$", RegexOption.IGNORE_CASE)

        for (p in parts) {
            val m1 = pairRegex.find(p)
            val m2 = revRegex.find(p)
            val (merchant, amt) = when {
                m1 != null -> m1.groupValues[1].trim() to (m1.groupValues[2].toDoubleOrNull() ?: 0.0)
                m2 != null -> m2.groupValues[2].trim() to (m2.groupValues[1].toDoubleOrNull() ?: 0.0)
                else -> continue
            }
            if (amt <= 0.0) continue
            val txType = if (Regex("\\b(received|credited|salary|refund|cashback|income)\\b", RegexOption.IGNORE_CASE).containsMatchIn(merchant)) {
                "CREDIT"
            } else "DEBIT"
            results.add(
                ExpenseEntry(
                    id = "exp_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                    amount = amt,
                    merchant = merchant.replaceFirstChar { it.uppercase() }.take(40),
                    category = categorize(merchant),
                    txType = txType,
                    source = "Quick Log",
                    note = p.take(80)
                )
            )
        }
        return results
    }

    fun categorize(merchant: String): String {
        val l = merchant.lowercase(Locale.ROOT)
        return when {
            listOf("chai", "tea", "coffee", "zomato", "swiggy", "food", "pizza", "burger", "lunch", "dinner", "breakfast", "cafe", "hotel", "snack").any { it in l } -> "Food"
            listOf("uber", "ola", "rapido", "auto", "metro", "train", "bus", "petrol", "diesel", "fuel", "cab", "flight", "travel", "ticket").any { it in l } -> "Travel"
            listOf("amazon", "flipkart", "myntra", "meesho", "mall", "shop", "store", "cloth", "shoe", "grocery", "blinkit", "zepto", "dmart").any { it in l } -> "Shopping"
            listOf("recharge", "jio", "airtel", "vi", "wifi", "broadband", "electricity", "bill", "gas", "water", "netflix", "spotify", "rent").any { it in l } -> "Bills"
            listOf("upi", "transfer", "sent", "friend", "p2p", "loan", "emi").any { it in l } -> "Transfer"
            else -> "Other"
        }
    }

    fun monthStartMs(): Long = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun summarizeMonth(expenses: List<ExpenseEntry>): String {
        val start = monthStartMs()
        val items = expenses.filter { it.timestampMs >= start }
        if (items.isEmpty()) return "No expenses logged this month yet. Try \"chai 40, uber 180\" or scan a bill."
        val spent = items.filter { it.txType == "DEBIT" }.sumOf { it.amount }
        val received = items.filter { it.txType == "CREDIT" }.sumOf { it.amount }
        val top = items.filter { it.txType == "DEBIT" }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries.sortedByDescending { it.value }
            .take(3)
            .joinToString(" • ") { "${it.key} ₹${it.value.toInt()}" }
        return buildString {
            append("Spent ₹${spent.toInt()}")
            if (received > 0) append(" • Received ₹${received.toInt()}")
            if (top.isNotBlank()) append("\nTop: $top")
        }
    }
}

object HubCatalog {

    val starterWorkflows: List<WorkflowPipeline> = listOf(
        WorkflowPipeline(
            id = "wf_yt_seo",
            name = "YouTube SEO Pipeline",
            category = "Creator",
            description = "Turns any topic into viral hooks, title variants, retention outline, and SEO tags.",
            steps = listOf(
                "Generate 5 scroll-stopping 2-second hooks",
                "Write 3 high-CTR titles and thumbnail text",
                "Draft beat-by-beat 45s Shorts script + SEO tags"
            )
        ),
        WorkflowPipeline(
            id = "wf_deep_brief",
            name = "Research → Verify → Brief",
            category = "Strategy",
            description = "Structured analysis with assumption checks and an executive summary.",
            steps = listOf(
                "Gather key facts, pros/cons, and comparisons",
                "Stress-test weak assumptions and risks",
                "Synthesize a crisp 5-bullet action plan"
            )
        ),
        WorkflowPipeline(
            id = "wf_code_ship",
            name = "Plan → Build → Audit",
            category = "Engineering",
            description = "Architects the solution, writes clean code, then reviews edge cases & security.",
            steps = listOf(
                "Design clean module structure and data model",
                "Implement minimal, type-safe production code",
                "Audit bugs, edge cases, and defensive security"
            )
        ),
        WorkflowPipeline(
            id = "wf_study_coach",
            name = "Study Notes + Quiz",
            category = "Learning",
            description = "Converts hard concepts into Hinglish revision notes, memory hooks, and 5 quiz items.",
            steps = listOf(
                "Explain core concept simply with real examples",
                "Create crisp revision bullets & memory hooks",
                "Generate 5 practice questions with answers"
            )
        ),
        WorkflowPipeline(
            id = "wf_repurpose",
            name = "1 Idea → 4 Platforms",
            category = "Growth",
            description = "Repurposes one raw idea into Shorts script, LinkedIn post, X thread, and caption.",
            steps = listOf(
                "Core message & emotional angle extraction",
                "Adapt for Shorts, X thread, and LinkedIn",
                "Add CTAs and pinned comment prompt"
            )
        )
    )

    val personas: List<PersonaPreset> = listOf(
        PersonaPreset(
            id = "p_mild",
            name = "Mild Friend",
            badge = "Chill",
            description = "Warm, clear, respectful everyday copilot in easy Hinglish or English.",
            samplePrompt = "Act as my calm, smart best friend. Help me plan my day with zero stress: 3 priorities and 1 quick win."
        ),
        PersonaPreset(
            id = "p_tapori",
            name = "Mumbaiya Bro",
            badge = "Fun",
            description = "High-energy street-smart Hinglish banter that still gives razor-sharp answers.",
            samplePrompt = "Full Mumbaiya Hinglish swag mein bata: subah jaldi uthne aur phone addiction kam karne ka solid jugaad kya hai?"
        ),
        PersonaPreset(
            id = "p_boss",
            name = "Confident Boss",
            badge = "Sharp",
            description = "Direct, executive-level decisions with zero fluff and high leverage.",
            samplePrompt = "Give me a blunt executive audit of my weekly routine: what should I cut, automate, and double down on?"
        ),
        PersonaPreset(
            id = "p_defender",
            name = "Cyber Defender",
            badge = "Safe",
            description = "Defensive security coach for phishing checks, privacy hardening, and safe browsing.",
            samplePrompt = "Give me a practical 7-point Android security & UPI scam defense checklist I can complete in 5 minutes."
        ),
        PersonaPreset(
            id = "p_creator",
            name = "Viral Creator",
            badge = "Growth",
            description = "Hook specialist focused on retention curves, storytelling, and crisp CTAs.",
            samplePrompt = "Give me 5 Shorts ideas about AI productivity apps that ordinary students can film on a phone today."
        ),
        PersonaPreset(
            id = "p_architect",
            name = "Code Architect",
            badge = "Dev",
            description = "Systems thinker who prioritizes clean Kotlin, modular design, and edge-case safety.",
            samplePrompt = "Design a clean offline-first MVVM architecture for an Android habit & expense app using Compose and StateFlow."
        )
    )

    val promptTemplates: List<PromptTemplate> = listOf(
        PromptTemplate(
            id = "t_hinglish",
            title = "Simple Hinglish Explainer",
            category = "Learning",
            content = "Explain [TOPIC] in super simple, natural Hinglish with real-life examples, step-by-step clarity, and a 3-bullet recap."
        ),
        PromptTemplate(
            id = "t_arch",
            title = "Architecture Decision Record",
            category = "Engineering",
            content = "Write a concise ADR comparing 2 approaches for [DECISION]: context, trade-offs, security risks, and final recommendation."
        ),
        PromptTemplate(
            id = "t_bug",
            title = "Root-Cause Debug Checklist",
            category = "Engineering",
            content = "Analyze this bug symptom: [SYMPTOM]. Rank top 3 root causes, exact verification checks, and the minimal safe fix."
        ),
        PromptTemplate(
            id = "t_hook",
            title = "High-Retention Video Hook Pack",
            category = "Creator",
            content = "Create 5 curiosity hooks, 3 spoken openers, and 1 visual twist for a 45-second video about [TOPIC]."
        ),
        PromptTemplate(
            id = "t_scam",
            title = "Message Safety Audit",
            category = "Security",
            content = "Inspect this message/URL for phishing, urgency tricks, fake domain clues, and tell me the safest next step: [TEXT]"
        )
    )

    fun estimateTokenCount(text: String): Int =
        if (text.isBlank()) 0 else ((text.trim().length + 3) / 4).coerceAtLeast(1)

    fun estimateCosts(inputTokens: Int, outputTokens: Int): List<ModelCostEstimate> {
        val totalTokens = (inputTokens + outputTokens).coerceAtLeast(0)
        fun row(name: String, tier: String, rate: Double, freeBuiltIn: Boolean) = ModelCostEstimate(
            modelName = name,
            tierLabel = tier,
            ratePerMillionUsd = rate,
            estimatedUsd = if (freeBuiltIn) 0.0 else (totalTokens / 1_000_000.0) * rate,
            isBuiltInFree = freeBuiltIn
        )
        return listOf(
            row("gemini-4-hydrogen", "Built-in Primary", 0.0, true),
            row("gemini-3.8-flash", "Built-in Analyst", 0.0, true),
            row("gemini-3.5-flash-lite", "Built-in Speed", 0.0, true),
            row("Flash-Lite (API ref)", "Paid ref", 0.25, false),
            row("DeepSeek-style (ref)", "Paid ref", 0.40, false),
            row("Flagship Pro (ref)", "Paid ref", 2.50, false),
            row("Reasoning Tier (ref)", "Paid ref", 6.00, false)
        )
    }
}
