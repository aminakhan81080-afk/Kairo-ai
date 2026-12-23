package com.example.hub

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.device.KairoAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

private const val TAG = "KairoUniversalTask"

@Serializable
data class PlannedDeviceTask(
    val action: String = "none",
    val app: String = "",
    val targetPackage: String = "",
    val url: String = "",
    val query: String = "",
    val text: String = "",
    val handle: String = "",
    val direction: String = "",
    val command: String = "",
    val submit: Boolean = true
)

/**
 * Universal Cross-App Task Engine for Kairo.
 * Resolves ANY installed launcher app visible via Android <queries>, routes deep-links
 * for major social/shopping/food/media apps (Instagram, YouTube, Spotify, Amazon, Flipkart,
 * Zomato, Swiggy, Blinkit, Telegram, X, Maps, Play Store, Chrome, etc.), and automates
 * in-app search/tap/type/scroll via KairoAccessibilityService when enabled.
 */
object KairoUniversalTaskEngine {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val actionKeywords = Regex(
        "(?i)\\b(open|khol|kholo|launch|start|search|dhund|dhoond|find|profile|account|page|play|chala|chalao|laga|lagao|send|bhej|bhejo|msg|message|whatsapp|call|dial|phone|sms|text|tap|click|press|daba|dabao|select|scroll|swipe|type|likh|likho|order|book|install|download|show|dikha|dikhao|back|home|recents|notifications|settings|wifi|bluetooth|alarm|torch|flash|screen|samne|instagram|insta|ig|youtube|yt|spotify|amazon|flipkart|myntra|meesho|zomato|swiggy|blinkit|zepto|telegram|snapchat|twitter|facebook|fb|linkedin|reddit|chrome|google|maps|gmail|netflix|hotstar|jiocinema|paytm|phonepe|gpay|uber|ola|rapido|playstore)\\b"
    )

    private val knownAppPackages = mapOf(
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "ig" to "com.instagram.android",
        "threads" to "com.instagram.barcelona",
        "whatsapp" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "yt" to "com.google.android.youtube",
        "youtube music" to "com.google.android.apps.youtube.music",
        "yt music" to "com.google.android.apps.youtube.music",
        "spotify" to "com.spotify.music",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "chrome" to "com.android.chrome",
        "telegram" to "org.telegram.messenger",
        "snapchat" to "com.snapchat.android",
        "snap" to "com.snapchat.android",
        "twitter" to "com.twitter.android",
        "x" to "com.twitter.android",
        "facebook" to "com.facebook.katana",
        "fb" to "com.facebook.katana",
        "linkedin" to "com.linkedin.android",
        "reddit" to "com.reddit.frontpage",
        "gmail" to "com.google.android.gm",
        "email" to "com.google.android.gm",
        "mail" to "com.google.android.gm",
        "messages" to "com.google.android.apps.messaging",
        "clock" to "com.android.deskclock",
        "amazon" to "in.amazon.mShop.android.shopping",
        "flipkart" to "com.flipkart.android",
        "myntra" to "com.myntra.android",
        "meesho" to "com.meesho.supply",
        "zomato" to "com.application.zomato",
        "swiggy" to "in.swiggy.android",
        "blinkit" to "com.grofers.customerapp",
        "zepto" to "com.zeptoconsumerapp",
        "uber" to "com.ubercab",
        "ola" to "com.olacabs.customer",
        "rapido" to "com.rapido.passenger",
        "paytm" to "net.one97.paytm",
        "phonepe" to "com.phonepe.app",
        "gpay" to "com.google.android.apps.nbu.paisa.user",
        "google pay" to "com.google.android.apps.nbu.paisa.user",
        "netflix" to "com.netflix.mediaclient",
        "hotstar" to "in.startv.hotstar",
        "jiocinema" to "com.jio.media.ondemand"
    )

    private val knownInstagramHandles = mapOf(
        "shah rukh khan" to "iamsrk",
        "shahrukh khan" to "iamsrk",
        "shahrukh" to "iamsrk",
        "srk" to "iamsrk",
        "salman khan" to "beingsalmankhan",
        "salman" to "beingsalmankhan",
        "aamir khan" to "aamirkhanproductions",
        "amir khan" to "aamirkhanproductions",
        "akshay kumar" to "akshaykumar",
        "hrithik roshan" to "hrithikroshan",
        "ranbir kapoor" to "ranbirkapoor",
        "ranveer singh" to "ranveersingh",
        "alia bhatt" to "aliaabhatt",
        "deepika padukone" to "deepikapadukone",
        "shraddha kapoor" to "shraddhakapoor",
        "katrina kaif" to "katrinakaif",
        "priyanka chopra" to "priyankachopra",
        "virat kohli" to "virat.kohli",
        "virat" to "virat.kohli",
        "ms dhoni" to "mahi7781",
        "dhoni" to "mahi7781",
        "rohit sharma" to "rohitsharma45",
        "hardik pandya" to "hardikpandya93",
        "sachin tendulkar" to "sachintendulkar",
        "narendra modi" to "narendramodi",
        "pm modi" to "narendramodi",
        "cristiano ronaldo" to "cristiano",
        "ronaldo" to "cristiano",
        "lionel messi" to "leomessi",
        "messi" to "leomessi",
        "neymar" to "neymarjr",
        "mrbeast" to "mrbeast",
        "carryminati" to "carryminati",
        "bhuvan bam" to "bhuvan.bam22",
        "ashish chanchlani" to "ashishchanchlani",
        "technical guruji" to "technicalguruji",
        "arijit singh" to "arijitsingh",
        "shreya ghoshal" to "shreyaghoshal",
        "diljit dosanjh" to "diljitdosanjh",
        "badshah" to "badboyshah",
        "elvish yadav" to "elvish_yadav"
    )

    /**
     * Instant 0ms deterministic Instagram profile/search launcher.
     * Handles: "Instagram par Shah Rukh Khan ki profile open kar", "insta pe @iamsrk kholo", etc.
     */
    fun tryFastInstagramProfile(context: Context, rawInput: String): FastPathOutcome? {
        val cleaned = rawInput.trim().trimEnd('.', ',', '!', '?', '।').trim()
        val lower = cleaned.lowercase(Locale.ROOT)
        if (!lower.contains("instagram") && !Regex("\\b(insta|ig)\\b").containsMatchIn(lower)) {
            return null
        }
        val handleMatch = Regex("@([a-zA-Z0-9._]{2,30})").find(cleaned)
        if (handleMatch != null) {
            return openInstagramProfileSync(context, handleMatch.groupValues[1], "")
        }
        val profileRegexes = listOf(
            Regex("(?i)(?:instagram|insta|ig)\\s+(?:pe|par|me|mein|on)?\\s*(.+?)\\s+(?:ki|ka|ke)?\\s*(?:profile|account|page|id)(?:\\s+(?:open|khol|kholo|dikha|dikhao|search|dhund|dhoond)(?:\\s+kar|\\s+karo|\\s+do)?)?$"),
            Regex("(?i)(?:open|show|search|find)\\s+(.+?)\\s+(?:ki\\s+|ka\\s+)?(?:profile|account|page|id)?\\s*(?:on\\s+|in\\s+)?(?:instagram|insta|ig)$"),
            Regex("(?i)(?:instagram|insta|ig)\\s+(?:pe|par|me|mein)\\s+(.+?)(?:\\s+(?:open|khol|kholo|search|dhund|dhoond|dikha|dikhao)(?:\\s+kar|\\s+karo|\\s+do)?)?$")
        )
        for (rx in profileRegexes) {
            val m = rx.find(cleaned) ?: continue
            val rawName = m.groupValues[1]
                .replace(Regex("(?i)\\b(ki|ka|ke|profile|account|page|id|open|kholo|khol|karo|kar|dikhao|dikha|search|dhundo|dhoond|mera|mere|meri)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (rawName.length in 2..40) {
                val knownHandle = knownInstagramHandles[rawName.lowercase(Locale.ROOT)] ?: ""
                return openInstagramProfileSync(context, knownHandle, rawName)
            }
        }
        return null
    }

    /**
     * Instant 0ms deterministic cross-app search deep-link router for major apps.
     * Handles: "Amazon pe earbuds search kar", "Flipkart pe phone dhund", "Zomato pe biryani", etc.
     */
    fun tryFastCrossAppSearch(context: Context, rawInput: String): FastPathOutcome? {
        val cleaned = rawInput.trim().trimEnd('.', ',', '!', '?', '।').trim()
        val m = Regex(
            "(?i)^(?:open\\s+)?(youtube\\s+music|yt\\s+music|youtube|yt|spotify|maps|google\\s+maps|amazon|flipkart|myntra|meesho|twitter|x|linkedin|reddit|play\\s+store|playstore|chrome|google)\\s+(?:pe|par|me|mein|on)?\\s*(.+?)(?:\\s+(?:search|dhund|dhoond|find|play|chala|chalao|laga|lagao|dikha|dikhao|open|khol|kholo|bata)(?:\\s+kar|\\s+karo|\\s+do)?)?$"
        ).find(cleaned) ?: return null

        val appName = m.groupValues[1].trim()
        val query = m.groupValues[2]
            .replace(Regex("(?i)\\b(pe|par|search|dhund|dhoond|find|play|chala|chalao|laga|lagao|dikha|dikhao|open|khol|kholo|kar|karo|do)$"), "")
            .trim()
        if (query.length < 2 || query.lowercase(Locale.ROOT) in setOf("open", "khol", "kholo", "start")) {
            return null
        }
        val enc = Uri.encode(query)
        val app = appName.lowercase(Locale.ROOT)
        val (pkg, url) = when {
            app.contains("youtube music") || app.contains("yt music") ->
                "com.google.android.apps.youtube.music" to "https://music.youtube.com/search?q=$enc"
            app.contains("youtube") || app == "yt" ->
                "com.google.android.youtube" to "https://www.youtube.com/results?search_query=$enc"
            app.contains("spotify") ->
                "com.spotify.music" to "spotify:search:$enc"
            app.contains("maps") ->
                "com.google.android.apps.maps" to "geo:0,0?q=$enc"
            app.contains("amazon") ->
                "in.amazon.mShop.android.shopping" to "https://www.amazon.in/s?k=$enc"
            app.contains("flipkart") ->
                "com.flipkart.android" to "https://www.flipkart.com/search?q=$enc"
            app.contains("myntra") ->
                "com.myntra.android" to "https://www.myntra.com/${Uri.encode(query.replace(' ', '-'))}"
            app.contains("meesho") ->
                "com.meesho.supply" to "https://www.meesho.com/search?q=$enc"
            app.contains("twitter") || app == "x" ->
                "com.twitter.android" to "https://x.com/search?q=$enc"
            app.contains("linkedin") ->
                "com.linkedin.android" to "https://www.linkedin.com/search/results/all/?keywords=$enc"
            app.contains("reddit") ->
                "com.reddit.frontpage" to "https://www.reddit.com/search/?q=$enc"
            app.contains("play store") || app.contains("playstore") ->
                "com.android.vending" to "market://search?q=$enc"
            else ->
                "com.android.chrome" to "https://www.google.com/search?q=$enc"
        }
        val okPkg = tryStartIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg))
        val ok = okPkg || tryStartIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        return if (ok) {
            FastPathOutcome(true, "${appName.replaceFirstChar { it.uppercase() }} Search", "Opened results for \"$query\".")
        } else {
            FastPathOutcome(false, "$appName Launch Failed", "Could not open $appName or browser for \"$query\".")
        }
    }

    private fun openInstagramProfileSync(
        context: Context,
        rawHandle: String,
        rawQuery: String
    ): FastPathOutcome {
        val handle = rawHandle.trim().trimStart('@').replace(Regex("[^a-zA-Z0-9._]"), "")
        if (handle.isNotBlank()) {
            val nativeUri = Uri.parse("instagram://user?username=$handle")
            val webUri = Uri.parse("https://www.instagram.com/$handle/")
            val openedApp = tryStartIntent(
                context,
                Intent(Intent.ACTION_VIEW, nativeUri).setPackage("com.instagram.android")
            ) || tryStartIntent(
                context,
                Intent(Intent.ACTION_VIEW, webUri).setPackage("com.instagram.android")
            )
            if (openedApp) {
                return FastPathOutcome(true, "Instagram → @$handle", "Opened @$handle profile directly inside Instagram!")
            }
            if (tryStartIntent(context, Intent(Intent.ACTION_VIEW, webUri))) {
                return FastPathOutcome(true, "Instagram Web → @$handle", "Instagram app not found — opened https://www.instagram.com/$handle/ in browser.")
            }
        }
        val launch = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
        if (launch != null && tryStartIntent(context, launch)) {
            return FastPathOutcome(
                true,
                "Instagram Opened",
                if (rawQuery.isNotBlank()) "Opened Instagram for \"$rawQuery\". Turn ON Kairo Assistant Helper to auto-search inside apps."
                else "Opened Instagram."
            )
        }
        val openedWeb = tryStartIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/")))
        return FastPathOutcome(openedWeb, "Instagram Web", if (openedWeb) "Instagram app not installed — opened instagram.com." else "Could not open Instagram.")
    }

    fun looksActionOriented(prompt: String): Boolean =
        actionKeywords.containsMatchIn(prompt)

    /**
     * Lists installed apps visible via Android <queries> (label -> packageName).
     */
    fun getVisibleInstalledApps(context: Context): List<Pair<String, String>> {
        return runCatching {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { info ->
                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                    val pkg = info.activityInfo?.packageName?.trim().orEmpty()
                    if (label.isNotBlank() && pkg.isNotBlank() && pkg != context.packageName) {
                        label to pkg
                    } else null
                }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase(Locale.ROOT) }
        }.getOrDefault(emptyList())
    }

    /**
     * Finds the best matching installed package for ANY user-spoken app name.
     */
    fun resolvePackageForApp(context: Context, rawAppName: String): Pair<String, String>? {
        val q = rawAppName.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return null

        val installed = getVisibleInstalledApps(context)
        knownAppPackages[q]?.let { knownPkg ->
            val found = installed.firstOrNull { it.second == knownPkg }
            if (found != null) return found
            if (context.packageManager.getLaunchIntentForPackage(knownPkg) != null) {
                return rawAppName.replaceFirstChar { it.uppercase() } to knownPkg
            }
        }

        val exact = installed.firstOrNull { it.first.equals(q, ignoreCase = true) }
        if (exact != null) return exact
        val starts = installed.firstOrNull { it.first.lowercase(Locale.ROOT).startsWith(q) }
        if (starts != null) return starts
        return installed.firstOrNull {
            it.first.lowercase(Locale.ROOT).contains(q) || it.second.lowercase(Locale.ROOT).contains(q)
        }
    }

    /**
     * Builds the compact AI planner system prompt with live app & accessibility awareness.
     */
    fun buildPlannerPrompt(context: Context): String {
        val apps = getVisibleInstalledApps(context).take(55).joinToString(", ") { "${it.first}(${it.second})" }
        val a11yOn = KairoAccessibilityService.isConnected()
        val activePkg = KairoAccessibilityService.activePackage.value
        val screenHint = if (a11yOn) {
            "Accessibility Helper is ON. Active app: ${activePkg.ifBlank { "unknown" }}."
        } else {
            "Accessibility Helper is OFF (only intents/deep-links/app-launches work; screen taps require user enabling Accessibility)."
        }
        return """
You are Kairo's Android Action Planner. Convert the user's request into ONE compact JSON object ONLY (no markdown, no explanation).
Schema:
{"action":"none|instagram_profile|open_url|search_in_app|launch_app|tap_text|type_text|press_enter|scroll|read_screen|global_action|whatsapp|call|sms","app":"","targetPackage":"","url":"","query":"","text":"","handle":"","direction":"down|up","command":"","submit":true}

Rules:
- If the user is just chatting or asking a general question (NOT asking to control the phone or open/search an app), return {"action":"none"}.
- For ANY Instagram profile request (e.g. "Instagram par Shah Rukh Khan ki profile open kar"), use {"action":"instagram_profile","handle":"iamsrk","query":"Shah Rukh Khan"} — put the real exact Instagram username in "handle" ONLY if you are certain (like iamsrk, virat.kohli, cristiano, narendramodi, shraddhakapoor, salmankhan, etc.); otherwise leave "handle":"" and put the full name in "query".
- For shopping/food/media/social searches on ANY app (Amazon, Flipkart, Myntra, Zomato, Swiggy, Blinkit, Zepto, YouTube, Spotify, Maps, Telegram, X/Twitter, Facebook, LinkedIn, Reddit, Play Store, Chrome/Google), use {"action":"search_in_app","app":"<app name>","query":"<search query>"}.
- For opening ANY installed app, use {"action":"launch_app","app":"<app name>","targetPackage":"<pkg if known>"}.
- For WhatsApp message/chat, Call, or SMS, use action="whatsapp" / "call" / "sms" with "command":"<short clean command>".
- For screen tap/click/type/scroll/read, use tap_text, type_text, press_enter, scroll, read_screen.
- For Home/Back/Recents/Notifications/Quick Settings, use global_action with "command":"home|back|recents|notifications|quick_settings".
- NEVER output dangerous or destructive actions (no deleting data, no payments, no passwords).

Environment:
$screenHint
Visible installed apps: $apps
""".trimIndent()
    }

    /**
     * Parses a JSON plan safely from Gemini output and executes the REAL Android action.
     */
    suspend fun executeRawPlanJson(
        context: Context,
        rawResponse: String,
        onTorchRequest: (Boolean) -> String,
        onExpenseParsed: (List<ExpenseEntry>) -> Unit
    ): String? {
        val jsonSlice = extractJsonObject(rawResponse) ?: return null
        val plan = runCatching { json.decodeFromString<PlannedDeviceTask>(jsonSlice) }
            .onFailure { Log.w(TAG, "Plan JSON parse failed: $jsonSlice", it) }
            .getOrNull() ?: return null

        if (plan.action.equals("none", ignoreCase = true) || plan.action.isBlank()) {
            return null
        }

        val outcome = executePlan(context, plan, onTorchRequest, onExpenseParsed)
        return "${outcome.title}: ${outcome.detail}"
    }

    suspend fun executePlan(
        context: Context,
        plan: PlannedDeviceTask,
        onTorchRequest: (Boolean) -> String,
        onExpenseParsed: (List<ExpenseEntry>) -> Unit
    ): FastPathOutcome = withContext(Dispatchers.Main) {
        when (plan.action.lowercase(Locale.ROOT)) {
            "instagram_profile" -> openInstagramProfile(context, plan.handle, plan.query)
            "open_url" -> openUrlSafe(context, plan.url, plan.targetPackage.ifBlank { null })
            "search_in_app" -> openAppAndSearch(context, plan.app.ifBlank { plan.targetPackage }, plan.query)
            "launch_app" -> launchAnyApp(context, plan.app, plan.targetPackage)
            "tap_text" -> {
                val label = plan.text.ifBlank { plan.query }
                if (KairoAccessibilityService.findAndClickText(label)) {
                    FastPathOutcome(true, "Tapped \"$label\"", "Clicked '$label' on active screen.")
                } else if (!KairoAccessibilityService.isConnected()) {
                    FastPathOutcome(false, "Accessibility Helper OFF", "Turn ON 'Kairo Assistant Helper' in Settings → Accessibility (Hub → Control) so Kairo can tap '$label' on screen.")
                } else {
                    FastPathOutcome(false, "Label Not Visible", "Could not find '$label' on the current screen.")
                }
            }
            "type_text" -> {
                val txt = plan.text.ifBlank { plan.query }
                if (KairoAccessibilityService.typeIntoEditable(txt, plan.submit)) {
                    FastPathOutcome(true, "Typed Text", "Entered \"$txt\" into the active field.")
                } else if (!KairoAccessibilityService.isConnected()) {
                    FastPathOutcome(false, "Accessibility Helper OFF", "Turn ON 'Kairo Assistant Helper' in Accessibility to type into apps.")
                } else {
                    FastPathOutcome(false, "No Active Field", "Open or tap an input field first so Kairo can type.")
                }
            }
            "press_enter" -> {
                val ok = KairoAccessibilityService.pressEnterOrSubmit()
                FastPathOutcome(ok, if (ok) "Submitted" else "Submit Unavailable", if (ok) "Pressed Enter/Send/Search." else "Could not find submit action on screen.")
            }
            "scroll" -> {
                val forward = !plan.direction.equals("up", ignoreCase = true)
                val ok = KairoAccessibilityService.scrollScreen(forward)
                FastPathOutcome(ok, if (forward) "Scroll Down" else "Scroll Up", if (ok) "Scrolled active screen." else "Enable Accessibility Helper or open a scrollable screen.")
            }
            "read_screen" -> {
                if (!KairoAccessibilityService.isConnected()) {
                    FastPathOutcome(false, "Accessibility Helper OFF", "Turn ON 'Kairo Assistant Helper' in Settings → Accessibility to read visible screen labels.")
                } else {
                    FastPathOutcome(true, "Screen Read", KairoAccessibilityService.readVisibleScreenSummary() ?: "No readable content.")
                }
            }
            "global_action" -> {
                val act = when (plan.command.lowercase(Locale.ROOT)) {
                    "home" -> AccessibilityService.GLOBAL_ACTION_HOME
                    "back" -> AccessibilityService.GLOBAL_ACTION_BACK
                    "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                    "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                    "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                    else -> AccessibilityService.GLOBAL_ACTION_HOME
                }
                val ok = KairoAccessibilityService.performSafeAction(act)
                FastPathOutcome(ok, "Action: ${plan.command}", if (ok) "Executed via Accessibility Helper." else "Enable 'Kairo Assistant Helper' in Settings → Accessibility.")
            }
            "whatsapp", "call", "sms" -> {
                val cmd = plan.command.ifBlank { "${plan.action} ${plan.query} ${plan.text}".trim() }
                HubDeviceHelper.runFastCommand(context, cmd, onTorchRequest, onExpenseParsed)
            }
            else -> FastPathOutcome(false, "No local match", "Unsupported action.")
        }
    }

    private suspend fun openInstagramProfile(
        context: Context,
        rawHandle: String,
        rawQuery: String
    ): FastPathOutcome {
        val handle = rawHandle.trim().trimStart('@').replace(Regex("[^a-zA-Z0-9._]"), "")
        if (handle.isNotBlank()) {
            val nativeUri = Uri.parse("instagram://user?username=$handle")
            val webUri = Uri.parse("https://www.instagram.com/$handle/")
            val openedApp = tryStartIntent(
                context,
                Intent(Intent.ACTION_VIEW, nativeUri).setPackage("com.instagram.android")
            ) || tryStartIntent(
                context,
                Intent(Intent.ACTION_VIEW, webUri).setPackage("com.instagram.android")
            )
            if (openedApp) {
                return FastPathOutcome(true, "Instagram → @$handle", "Opened @$handle profile directly inside Instagram!")
            }
            val openedWeb = tryStartIntent(context, Intent(Intent.ACTION_VIEW, webUri))
            if (openedWeb) {
                return FastPathOutcome(true, "Instagram Web → @$handle", "Instagram app not found — opened https://instagram.com/$handle in browser.")
            }
        }
        // Fallback: open Instagram and run automated Accessibility search for the full name!
        val query = rawQuery.ifBlank { handle }
        val launch = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
        if (launch != null && tryStartIntent(context, launch)) {
            if (query.isNotBlank() && KairoAccessibilityService.isConnected()) {
                val searched = KairoAccessibilityService.automateSearchInActiveApp("com.instagram.android", query)
                return if (searched) {
                    FastPathOutcome(true, "Instagram Search", "Opened Instagram and searched \"$query\".")
                } else {
                    FastPathOutcome(true, "Instagram Opened", "Opened Instagram, couldn't tap search bar automatically for \"$query\".")
                }
            }
            return FastPathOutcome(
                true,
                "Instagram Opened",
                if (query.isNotBlank()) "Opened Instagram. Turn ON 'Kairo Assistant Helper' in Hub → Control to auto-search \"$query\" inside Instagram."
                else "Opened Instagram."
            )
        }
        val fallbackWeb = Uri.parse("https://www.instagram.com/")
        tryStartIntent(context, Intent(Intent.ACTION_VIEW, fallbackWeb))
        return FastPathOutcome(false, "Instagram Missing", "Instagram app is not installed — opened instagram.com.")
    }

    private suspend fun openAppAndSearch(
        context: Context,
        rawApp: String,
        rawQuery: String
    ): FastPathOutcome {
        val app = rawApp.trim().lowercase(Locale.ROOT)
        val q = rawQuery.trim()
        val enc = Uri.encode(q)

        // Direct deep-link URLs for fast, 1-shot accuracy across popular apps
        val deepLink: Pair<String?, String>? = when {
            app.contains("instagram") || app == "insta" || app == "ig" -> {
                return openInstagramProfile(context, "", q)
            }
            app.contains("youtube music") || app.contains("yt music") ->
                "com.google.android.apps.youtube.music" to "https://music.youtube.com/search?q=$enc"
            app.contains("youtube") || app == "yt" ->
                "com.google.android.youtube" to "https://www.youtube.com/results?search_query=$enc"
            app.contains("spotify") ->
                "com.spotify.music" to "spotify:search:$enc"
            app.contains("maps") ->
                "com.google.android.apps.maps" to "geo:0,0?q=$enc"
            app.contains("amazon") ->
                "in.amazon.mShop.android.shopping" to "https://www.amazon.in/s?k=$enc"
            app.contains("flipkart") ->
                "com.flipkart.android" to "https://www.flipkart.com/search?q=$enc"
            app.contains("myntra") ->
                "com.myntra.android" to "https://www.myntra.com/${Uri.encode(q.replace(' ', '-'))}"
            app.contains("meesho") ->
                "com.meesho.supply" to "https://www.meesho.com/search?q=$enc"
            app.contains("twitter") || app == "x" ->
                "com.twitter.android" to "https://x.com/search?q=$enc"
            app.contains("linkedin") ->
                "com.linkedin.android" to "https://www.linkedin.com/search/results/all/?keywords=$enc"
            app.contains("reddit") ->
                "com.reddit.frontpage" to "https://www.reddit.com/search/?q=$enc"
            app.contains("play store") || app.contains("playstore") ->
                "com.android.vending" to "market://search?q=$enc"
            app.contains("chrome") || app.contains("google") || app.contains("browser") ->
                "com.android.chrome" to "https://www.google.com/search?q=$enc"
            else -> null
        }

        if (deepLink != null) {
            val (pkg, url) = deepLink
            val okPkg = pkg != null && tryStartIntent(
                context,
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
            )
            val okAny = okPkg || tryStartIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            if (okAny) {
                return FastPathOutcome(true, "${rawApp.replaceFirstChar { it.uppercase() }} Search", "Opened search results for \"$q\".")
            }
        }

        // Universal fallback for ANY OTHER installed app (Zomato, Swiggy, Blinkit, Zepto, Telegram, Snapchat, Hotstar, etc.)!
        val resolved = resolvePackageForApp(context, rawApp)
            ?: return FastPathOutcome(false, "App Not Found", "Could not find installed app '$rawApp' on this phone.")

        val (label, pkg) = resolved
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return FastPathOutcome(false, "$label Unavailable", "Could not launch $label ($pkg).")
        if (!tryStartIntent(context, launch)) {
            return FastPathOutcome(false, "$label Launch Failed", "Android blocked launching $label.")
        }

        if (q.isNotBlank() && KairoAccessibilityService.isConnected()) {
            val automated = KairoAccessibilityService.automateSearchInActiveApp(pkg, q)
            return if (automated) {
                FastPathOutcome(true, "$label → \"$q\"", "Opened $label and searched \"$q\" automatically!")
            } else {
                FastPathOutcome(true, "$label Opened", "Opened $label, but couldn't locate its search box automatically for \"$q\".")
            }
        }
        return FastPathOutcome(
            true,
            "$label Opened",
            if (q.isNotBlank()) "Opened $label. Enable 'Kairo Assistant Helper' in Settings → Accessibility to auto-search \"$q\"."
            else "Launched $label."
        )
    }

    private fun launchAnyApp(context: Context, rawApp: String, rawPkg: String): FastPathOutcome {
        if (rawPkg.isNotBlank()) {
            val direct = context.packageManager.getLaunchIntentForPackage(rawPkg)
            if (direct != null && tryStartIntent(context, direct)) {
                return FastPathOutcome(true, "Opened ${rawApp.ifBlank { rawPkg }}", "Launched successfully.")
            }
        }
        val resolved = resolvePackageForApp(context, rawApp)
            ?: return FastPathOutcome(false, "App Not Found", "Could not find '$rawApp' installed on this phone.")
        val (label, pkg) = resolved
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return FastPathOutcome(false, "$label Unavailable", "Could not open $label.")
        return if (tryStartIntent(context, launch)) {
            FastPathOutcome(true, "Opened $label", "Launched $label directly.")
        } else {
            FastPathOutcome(false, "$label Launch Failed", "Could not start $label.")
        }
    }

    private fun openUrlSafe(context: Context, rawUrl: String, targetPkg: String?): FastPathOutcome {
        val url = rawUrl.trim()
        if (url.isBlank() || (!url.startsWith("https://") && !url.startsWith("http://") && !url.startsWith("instagram://") && !url.startsWith("spotify://") && !url.startsWith("geo:") && !url.startsWith("mailto:") && !url.startsWith("market://"))) {
            return FastPathOutcome(false, "Invalid Link", "Skipped unsafe or empty link.")
        }
        val uri = Uri.parse(url)
        val okPkg = !targetPkg.isNullOrBlank() && tryStartIntent(context, Intent(Intent.ACTION_VIEW, uri).setPackage(targetPkg))
        val ok = okPkg || tryStartIntent(context, Intent(Intent.ACTION_VIEW, uri))
        return if (ok) FastPathOutcome(true, "Opened Link", "Launched $url")
        else FastPathOutcome(false, "Link Failed", "No app available to open $url")
    }

    private fun tryStartIntent(context: Context, intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            context.startActivity(intent)
            true
        }.onFailure { err ->
            Log.e(TAG, "startActivity failed for ${intent.action} ${intent.data} pkg=${intent.`package`}: ${err.message}", err)
        }.getOrDefault(false)
    }

    private fun extractJsonObject(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }
}
