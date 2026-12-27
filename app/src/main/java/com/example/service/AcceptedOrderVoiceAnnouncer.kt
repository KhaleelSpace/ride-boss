package com.example.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.model.RideRuleInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.ArrayDeque
import java.util.LinkedHashSet
import java.util.Locale

/**
 * Device-local TTS manager. It never makes or changes ride decisions.
 * Confirmed order announcements are accepted only from the positive Rapido confirmation callback.
 */
object AcceptedOrderVoiceAnnouncer {
    private const val TAG = "RideBossAcceptedVoice"
    private const val PREFS_NAME = "ride_boss_accepted_order_voice"
    private const val SPOKEN_IDS_KEY = "spoken_order_ids_v1"
    private const val MAX_SPOKEN_IDS = 256
    private const val MAX_QUEUE_SIZE = 8
    private const val MAX_QUEUE_AGE_MS = 20_000L
    private const val RETRY_DELAY_MS = 450L

    private data class Utterance(
        val id: String,
        val text: String,
        val persistent: Boolean,
        val enqueuedAtMs: Long,
        val language: String,
        val attempt: Int = 0
    ) {
        val platformUtteranceId: String
            get() = if (attempt == 0) id else "$id-retry-$attempt"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()
    private val queue = ArrayDeque<Utterance>()
    private val pendingIds = mutableSetOf<String>()
    private val spokenIds = LinkedHashSet<String>()
    private val initCallbacks = mutableListOf<Pair<String, (Boolean) -> Unit>>()

    @Volatile private var appContext: Context? = null
    private var tts: TextToSpeech? = null
    private var initializing = false
    private var initialized = false
    private var selectedLanguage = "en"
    private var languageAvailable = false
    private var current: Utterance? = null

    fun prepare(context: Context, language: String) {
        val app = context.applicationContext
        mainHandler.post {
            appContext = app
            ensureEngine(app, language, null)
        }
    }

    /** Speech is scheduled only after the caller has checked a genuine Rapido confirmation. */
    suspend fun announceConfirmed(
        context: Context,
        announcementId: String,
        offer: RideRuleInput,
        language: String
    ) {
        val id = announcementId.trim().take(240)
        if (id.isBlank() || !mediaVolumeReady(context)) return
        val text = AcceptedOrderVoicePolicy.buildAnnouncement(
            language = language,
            fareRupees = offer.fareInRupees,
            dropArea = offer.dropArea
        ) ?: return

        val wasAlreadySpoken = withContext(Dispatchers.IO) {
            val stored = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(SPOKEN_IDS_KEY, emptySet())
                .orEmpty()
            stored.contains(id)
        }
        if (wasAlreadySpoken) return

        val reserved = synchronized(stateLock) {
            if (id in pendingIds || id in spokenIds) false
            else {
                pendingIds.add(id)
                true
            }
        }
        if (!reserved) return

        mainHandler.post {
            val app = context.applicationContext
            appContext = app
            enqueue(
                app,
                Utterance(
                    id = id,
                    text = text,
                    persistent = true,
                    enqueuedAtMs = android.os.SystemClock.elapsedRealtime(),
                    language = AcceptedOrderVoicePolicy.normalizeLanguage(language)
                ),
                language
            )
        }
    }

    fun testVoice(
        context: Context,
        language: String,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val app = context.applicationContext
        mainHandler.post {
            appContext = app
            ensureEngine(app, language) { ready ->
                if (!ready) {
                    onResult(false, "The selected Android TTS voice is unavailable. Install its voice data in Android Text-to-Speech settings.")
                } else if (!mediaVolumeReady(app)) {
                    onResult(false, "Media volume is zero. Increase media volume to test the voice.")
                } else {
                    enqueue(
                        app,
                        Utterance(
                            id = "preview-${System.currentTimeMillis()}",
                            text = requireNotNull(
                                AcceptedOrderVoicePolicy.buildAnnouncement(language, 120f, "Charminar")
                            ),
                            persistent = false,
                            enqueuedAtMs = android.os.SystemClock.elapsedRealtime(),
                            language = AcceptedOrderVoicePolicy.normalizeLanguage(language)
                        ),
                        language
                    )
                    onResult(true, "Test voice queued.")
                }
            }
        }
    }

    fun stopPending() {
        mainHandler.post {
            queue.clear()
            synchronized(stateLock) { pendingIds.clear() }
            current = null
            tts?.stop()
        }
    }

    fun shutdown() {
        mainHandler.post {
            queue.clear()
            synchronized(stateLock) { pendingIds.clear() }
            current = null
            initCallbacks.clear()
            tts?.stop()
            tts?.shutdown()
            tts = null
            initializing = false
            initialized = false
            languageAvailable = false
            appContext = null
        }
    }

    private fun enqueue(context: Context, utterance: Utterance, language: String) {
        if (utterance.persistent && !synchronized(stateLock) { utterance.id in pendingIds }) return
        if (queue.size >= MAX_QUEUE_SIZE) {
            val dropped = queue.removeFirst()
            if (dropped.persistent) synchronized(stateLock) { pendingIds.remove(dropped.id) }
        }
        queue.addLast(utterance)
        ensureEngine(context, language) { ready ->
            if (!ready) {
                discardQueued(utterance.id)
                Log.w(TAG, "Selected TTS language is missing or unsupported.")
            } else {
                flushQueue()
            }
        }
    }

    private fun ensureEngine(
        context: Context,
        language: String,
        onReady: ((Boolean) -> Unit)?
    ) {
        selectedLanguage = AcceptedOrderVoicePolicy.normalizeLanguage(language)
        val existing = tts
        if (existing != null && initialized) {
            languageAvailable = applyLanguage(existing, selectedLanguage)
            onReady?.invoke(languageAvailable)
            if (languageAvailable) flushQueue()
            return
        }

        if (onReady != null) initCallbacks.add(selectedLanguage to onReady)
        if (initializing) return

        initializing = true
        tts = TextToSpeech(context.applicationContext) { status ->
            mainHandler.post {
                initializing = false
                val engine = tts
                if (status == TextToSpeech.SUCCESS && engine != null) {
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    engine.setSpeechRate(1.1f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                val completed = current
                                if (completed != null && completed.platformUtteranceId == utteranceId) {
                                    current = null
                                    if (completed.persistent) {
                                        synchronized(stateLock) { pendingIds.remove(completed.id) }
                                    }
                                }
                                flushQueue()
                            }
                        }

                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                val active = current
                                if (active != null && active.platformUtteranceId == utteranceId) {
                                    current = null
                                    retryOrDrop(active)
                                } else {
                                    flushQueue()
                                }
                            }
                        }
                    })
                    initialized = true
                    languageAvailable = applyLanguage(engine, selectedLanguage)
                } else {
                    initialized = false
                    languageAvailable = false
                    Log.w(TAG, "Android TextToSpeech initialization failed: status=$status")
                }
                val callbacks = initCallbacks.toList()
                initCallbacks.clear()
                callbacks.forEach { (requestedLanguage, callback) ->
                    val readyForRequestedLanguage = engine != null &&
                        applyLanguage(engine, requestedLanguage)
                    callback(readyForRequestedLanguage)
                }
                flushQueue()
            }
        }
    }

    private fun applyLanguage(engine: TextToSpeech, language: String): Boolean {
        val locale = when (AcceptedOrderVoicePolicy.normalizeLanguage(language)) {
            "hi" -> Locale.forLanguageTag("hi-IN")
            "te" -> Locale.forLanguageTag("te-IN")
            else -> Locale.forLanguageTag("en-IN")
        }
        return try {
            engine.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
        } catch (error: Exception) {
            Log.w(TAG, "Could not set TTS language $language", error)
            false
        }
    }

    private fun flushQueue() {
        if (!initialized || current != null) return
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - next.enqueuedAtMs > MAX_QUEUE_AGE_MS) {
                if (next.persistent) synchronized(stateLock) { pendingIds.remove(next.id) }
                continue
            }
            val context = appContext
            if (context == null || !mediaVolumeReady(context)) {
                if (next.persistent) synchronized(stateLock) { pendingIds.remove(next.id) }
                continue
            }

            val engine = tts ?: return
            if (!applyLanguage(engine, next.language)) {
                if (next.persistent) synchronized(stateLock) { pendingIds.remove(next.id) }
                Log.w(TAG, "Dropping an utterance because its selected TTS language is unavailable.")
                continue
            }
            val result = try {
                engine.speak(next.text, TextToSpeech.QUEUE_ADD, null, next.platformUtteranceId)
            } catch (error: Exception) {
                Log.w(TAG, "TTS speak call failed", error)
                TextToSpeech.ERROR
            }
            if (result == TextToSpeech.SUCCESS) {
                current = next
                if (next.persistent) {
                    synchronized(stateLock) { spokenIds.add(next.id) }
                    persistSpokenId(next.id)
                }
                return
            }
            retryOrDrop(next)
        }
    }

    private fun retryOrDrop(utterance: Utterance) {
        if (utterance.attempt < 1 && android.os.SystemClock.elapsedRealtime() - utterance.enqueuedAtMs <= MAX_QUEUE_AGE_MS) {
            mainHandler.postDelayed({
                queue.addFirst(utterance.copy(attempt = utterance.attempt + 1))
                flushQueue()
            }, RETRY_DELAY_MS)
        } else {
            synchronized(stateLock) {
                pendingIds.remove(utterance.id)
                spokenIds.remove(utterance.id)
            }
            if (utterance.persistent) removeSpokenId(utterance.id)
            flushQueue()
        }
    }

    private fun discardQueued(id: String) {
        val iterator = queue.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (item.id == id) {
                iterator.remove()
                if (item.persistent) synchronized(stateLock) { pendingIds.remove(item.id) }
            }
        }
    }

    private fun persistSpokenId(id: String) {
        persistenceScope.launch {
            val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return@launch
            synchronized(prefs) {
                val ids = LinkedHashSet(prefs.getStringSet(SPOKEN_IDS_KEY, emptySet()).orEmpty())
                ids.add(id)
                while (ids.size > MAX_SPOKEN_IDS) ids.remove(ids.first())
                prefs.edit().putStringSet(SPOKEN_IDS_KEY, ids).commit()
            }
        }
    }

    private fun removeSpokenId(id: String) {
        persistenceScope.launch {
            val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return@launch
            synchronized(prefs) {
                val ids = LinkedHashSet(prefs.getStringSet(SPOKEN_IDS_KEY, emptySet()).orEmpty())
                ids.remove(id)
                prefs.edit().putStringSet(SPOKEN_IDS_KEY, ids).commit()
            }
        }
    }

    private fun mediaVolumeReady(context: Context): Boolean {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return try {
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 0
        } catch (_: Exception) {
            false
        }
    }
}
