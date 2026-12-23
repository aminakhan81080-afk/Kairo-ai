package com.example.device

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.widget.Toast
import com.example.data.DeviceTelemetry
import java.io.InputStream
import java.util.Locale

private const val TAG = "OmniDevice"

object DeviceTelemetryReader {
    fun readBattery(context: Context): Pair<Int, Boolean> {
        return try {
            val intent = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            pct to charging
        } catch (e: Exception) {
            Log.w(TAG, "Battery read failed", e)
            0 to false
        }
    }

    @SuppressLint("MissingPermission")
    fun fetchBestLastKnownLocation(context: Context): DeviceTelemetry {
        val (pct, charging) = readBattery(context)
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return DeviceTelemetry(
                    batteryPercent = pct,
                    isCharging = charging,
                    locationStatus = "Location service unavailable"
                )

            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var best: Location? = null
            for (provider in providers) {
                try {
                    if (lm.isProviderEnabled(provider)) {
                        val loc = lm.getLastKnownLocation(provider)
                        if (loc != null && (best == null || loc.accuracy < best.accuracy)) {
                            best = loc
                        }
                    }
                } catch (_: SecurityException) {
                    return DeviceTelemetry(
                        batteryPercent = pct,
                        isCharging = charging,
                        locationStatus = "Location permission required"
                    )
                } catch (_: Exception) {
                }
            }

            if (best != null) {
                DeviceTelemetry(
                    batteryPercent = pct,
                    isCharging = charging,
                    latitude = best.latitude,
                    longitude = best.longitude,
                    accuracyMeters = best.accuracy,
                    locationTimestampMs = best.time,
                    locationStatus = "Live GPS lock (±${best.accuracy.toInt()}m)"
                )
            } else {
                DeviceTelemetry(
                    batteryPercent = pct,
                    isCharging = charging,
                    locationStatus = "No cached GPS fix yet — ensure Location is ON"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Location fetch error", e)
            DeviceTelemetry(
                batteryPercent = pct,
                isCharging = charging,
                locationStatus = e.localizedMessage ?: "Location unavailable"
            )
        }
    }
}

class OmniTtsController(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale("en", "IN")
                tts?.setSpeechRate(1.03f)
                tts?.setPitch(1.0f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingChanged(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        onSpeakingChanged(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        onSpeakingChanged(false)
                    }
                })
            }
        }
    }

    fun speak(text: String) {
        if (!ready) return
        val cleaned = text.replace(Regex("[*#`_]+"), "").take(600)
        if (cleaned.isBlank()) return
        tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "omni_${System.currentTimeMillis()}")
    }

    fun stop() {
        try {
            tts?.stop()
            onSpeakingChanged(false)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
        } catch (_: Exception) {
        }
    }
}

class OmniSpeechController(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit
) {
    private var recognizer: SpeechRecognizer? = null

    fun startListening(languageTag: String = "hi-IN") {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition is not available on this device.")
            return
        }
        try {
            stop()
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        onListeningChanged(true)
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        onListeningChanged(false)
                    }

                    override fun onError(error: Int) {
                        onListeningChanged(false)
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Audio recording issue"
                            SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — try speaking clearly"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard"
                            SpeechRecognizer.ERROR_NETWORK -> "Network required for speech recognition"
                            else -> "Voice capture stopped ($error)"
                        }
                        onError(msg)
                    }

                    override fun onResults(results: Bundle?) {
                        onListeningChanged(false)
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                        val text = if (scores != null && scores.size == matches.size && matches.isNotEmpty()) {
                            matches.indices
                                .filter { matches[it].isNotBlank() }
                                .maxByOrNull { scores[it] }
                                ?.let { matches[it] }
                                ?: matches.firstOrNull { it.isNotBlank() }.orEmpty()
                        } else {
                            matches.firstOrNull { it.isNotBlank() }.orEmpty()
                        }
                        if (text.isNotBlank()) onResult(text.trim())
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull { it.isNotBlank() }
                            .orEmpty()
                        if (partial.isNotBlank()) onPartial(partial.trim())
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            onListeningChanged(false)
            onError(e.localizedMessage ?: "Could not start microphone")
        }
    }

    fun stop() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
            recognizer = null
            onListeningChanged(false)
        } catch (_: Exception) {
        }
    }
}

class SirenAlertController(private val context: Context) {
    private var ringtone: Ringtone? = null

    fun startSiren() {
        stopSiren()
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                }
                play()
            }
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), 0)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(longArrayOf(0, 400, 200, 400), 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Siren start failed", e)
        }
    }

    fun stopSiren() {
        try {
            ringtone?.stop()
            ringtone = null
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.cancel()
        } catch (_: Exception) {
        }
    }
}

object SafeIntents {
    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    fun shareText(context: Context, title: String, text: String) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, title))
        } catch (e: Exception) {
            Toast.makeText(context, "Share unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    fun openSmsDraft(context: Context, phone: String, message: String) {
        try {
            val cleanPhone = phone.filter { it.isDigit() || it == '+' }
            val uri = Uri.parse("smsto:$cleanPhone")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", message)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            shareText(context, "Emergency Alert", message)
        }
    }

    fun openUrl(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show()
        }
    }

    fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int = 1024): Bitmap? {
        return try {
            var input: InputStream? = context.contentResolver.openInputStream(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(input, null, bounds)
            input?.close()

            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            input = context.contentResolver.openInputStream(uri)
            val bmp = BitmapFactory.decodeStream(input, null, decodeOpts)
            input?.close()
            bmp
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decode picked image", e)
            null
        }
    }
}
