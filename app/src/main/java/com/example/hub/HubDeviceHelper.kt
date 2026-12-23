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
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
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
            "whatsapp" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/"))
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

        // 4. YouTube search intent
        if (lower.startsWith("youtube ") || lower.contains("yt search")) {
            val query = text.replace(Regex("(?i)^(youtube|yt\\s+search|search\\s+youtube)\\s*"), "").trim()
            if (query.isNotBlank()) {
                val uri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                return FastPathOutcome(true, "YouTube Search", "Opening results for \"$query\"")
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

        // 6. Standard app/settings launch
        val appMap = listOf(
            "wifi" to ("wifi" to "Wi-Fi Settings"),
            "bluetooth" to ("bluetooth" to "Bluetooth Settings"),
            "display" to ("display" to "Display Settings"),
            "sound" to ("sound" to "Sound Settings"),
            "camera" to ("camera" to "Camera"),
            "maps" to ("maps" to "Maps"),
            "youtube" to ("youtube" to "YouTube"),
            "whatsapp" to ("whatsapp" to "WhatsApp"),
            "dialer" to ("dialer" to "Dialer"),
            "calculator" to ("calculator" to "Calculator"),
            "calendar" to ("calendar" to "Calendar"),
            "play store" to ("playstore" to "Play Store")
        )
        for ((kw, pair) in appMap) {
            if (lower.contains(kw)) {
                return openSafeIntent(context, pair.first, pair.second)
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
