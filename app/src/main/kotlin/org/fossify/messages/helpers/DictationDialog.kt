package org.fossify.messages.helpers

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.view.Window
import android.view.WindowManager
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.messages.R
import org.fossify.messages.databinding.DialogDictationBinding

class DictationDialog(
    private val activity: Activity,
    initialText: String = "",
    private val onSend: (String) -> Unit
) {
    private val ui = DialogDictationBinding.inflate(activity.layoutInflater)
    private val dialog = Dialog(activity)
    private val density = activity.resources.displayMetrics.density
    private var recognizer: SpeechRecognizer? = null
    private var completed = initialText.trim()
    private var partial = ""
    private var finishing = false
    private var stopping = false
    private val timeout = Runnable { pause(R.string.voice_paused) }

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    fun start() {
        val accent = activity.getProperPrimaryColor()
        val text = activity.getProperTextColor()
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(ui.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setOnDismissListener { release() }
        ui.root.background = GradientDrawable().apply {
            cornerRadius = 28 * density
            setColor(activity.getProperBackgroundColor())
        }
        ui.status.setTextColor(text)
        ui.words.setTextColor(text)
        ui.words.setHintTextColor(text and 0x00ffffff or 0x99000000.toInt())
        ui.words.setHint(R.string.voice_live_hint)
        ui.discard.setTextColor(text)
        ui.done.setTextColor(accent)
        ui.halo.background = circle(accent)
        ui.halo.alpha = 0.24f
        ui.mic.background = circle(accent)
        ui.mic.setColorFilter(accent.getContrastColor())
        val frame = ui.mic.parent as View
        frame.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val size = (minOf(right - left, bottom - top) * 0.78f).toInt()
            val inset = size / 5
            ui.mic.setPadding(inset, inset, inset, inset)
            for (view in listOf(ui.mic, ui.halo)) {
                if (view.layoutParams.width != size) {
                    view.layoutParams = view.layoutParams.apply { width = size; height = size }
                }
            }
        }
        ui.discard.setOnClickListener { cancel() }
        ui.done.contentDescription = activity.getString(R.string.voice_done_send)
        ui.done.setOnClickListener {
            if (finishing || !dialog.isShowing) return@setOnClickListener
            finishing = true
            ui.done.isEnabled = false
            ui.mic.isEnabled = false
            if (recognizer == null) commit() else stop()
        }
        ui.mic.setOnClickListener { if (recognizer == null) listen() else stop() }
        render()
        dialog.show()
        val config = activity.resources.configuration
        dialog.window?.setLayout(
            (minOf(config.screenWidthDp * 0.92f, 480f) * density).toInt(),
            (minOf(config.screenHeightDp * 0.82f, 600f) * density).toInt()
        )
        listen()
    }

    private fun listen() {
        if (!dialog.isShowing || recognizer != null) return
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
                pause(R.string.voice_service_missing)
                return
            }
            AudioPlayerManager.release()
            val engine = SpeechRecognizer.createSpeechRecognizer(activity)
            recognizer = engine
            engine.setRecognitionListener(Listener(engine))
            ui.status.setText(R.string.voice_starting)
            ui.mic.setContentDescription(activity.getString(R.string.voice_pause))
            ui.mic.alpha = 1f
            ui.halo.visibility = View.VISIBLE
            dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
        } catch (_: RuntimeException) {
            pause(R.string.voice_service_missing)
        }
    }

    private fun stop() {
        if (stopping) return
        stopping = true
        ui.status.setText(R.string.voice_finishing)
        ui.root.removeCallbacks(timeout)
        ui.root.postDelayed(timeout, 3500L)
        try {
            recognizer?.stopListening()
        } catch (_: RuntimeException) {
            pause(R.string.voice_retry)
        }
    }

    private fun release() {
        ui.root.removeCallbacks(timeout)
        dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val engine = recognizer
        recognizer = null
        engine?.destroy()
    }

    fun cancel() {
        release()
        dialog.dismiss()
    }

    private fun combined() = listOf(completed, partial).filter { it.isNotBlank() }.joinToString(" ")

    private fun render() {
        ui.words.text = combined()
        ui.scroll.post { ui.scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun pause(status: Int) {
        release()
        completed = combined()
        partial = ""
        stopping = false
        render()
        if (finishing) {
            commit()
            return
        }
        finishing = false
        ui.status.setText(status)
        ui.mic.contentDescription = activity.getString(R.string.voice_dictate)
        ui.mic.alpha = 0.65f
        ui.halo.visibility = View.INVISIBLE
    }

    private fun commit() {
        if (!dialog.isShowing) return
        cancel()
        if (completed.isNotBlank()) onSend(completed)
    }

    private inner class Listener(private val engine: SpeechRecognizer) : RecognitionListener {
        private fun active() = recognizer === engine && dialog.isShowing
        private fun words(data: Bundle?) =
            data?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()

        override fun onPartialResults(partialResults: Bundle?) {
            if (!active()) return
            val hypothesis = words(partialResults)
            if (hypothesis.isNotEmpty()) {
                // Each hypothesis revises the entire current phrase.
                partial = hypothesis
                render()
            }
        }

        override fun onResults(results: Bundle?) {
            if (!active()) return
            partial = words(results).ifBlank { partial }
            pause(if (partial.isBlank()) R.string.voice_retry else R.string.voice_paused)
        }

        override fun onError(error: Int) {
            if (!active()) return
            pause(when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_mic_permission
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.voice_network
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_retry
                else -> R.string.voice_service_missing
            })
        }

        override fun onReadyForSpeech(params: Bundle?) {
            if (active() && !stopping) ui.status.setText(R.string.voice_speak)
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (!active()) return
            val scale = 1.05f + rmsdB.coerceIn(0f, 12f) / 60f
            ui.halo.scaleX = scale
            ui.halo.scaleY = scale
        }

        override fun onEndOfSpeech() {
            if (active() && !stopping) {
                ui.status.setText(R.string.voice_finishing)
                ui.root.postDelayed(timeout, 5000L)
            }
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
