package org.fossify.messages.helpers

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.fossify.commons.extensions.toast
import org.fossify.messages.R

class DictationDialog(private val activity: Activity, private val onTranscript: (String) -> Unit) : RecognitionListener {
    private var recognizer: SpeechRecognizer? = null
    private val dialog = AlertDialog.Builder(activity)
        .setTitle(R.string.voice_listening)
        .setMessage(activity.getString(R.string.voice_starting))
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.voice_done, null)
        .setOnDismissListener { cancel() }
        .create()

    fun start() {
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
                activity.toast(R.string.voice_service_missing, length = Toast.LENGTH_LONG)
                return
            }
            AudioPlayerManager.release()
            val engine = SpeechRecognizer.createSpeechRecognizer(activity)
            recognizer = engine
            engine.setRecognitionListener(this)
            dialog.show()
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                it.isEnabled = false
                engine.stopListening()
            }
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
        } catch (_: RuntimeException) {
            cancel()
            activity.toast(R.string.voice_service_missing, length = Toast.LENGTH_LONG)
        }
    }

    fun cancel() {
        val engine = recognizer ?: return
        recognizer = null
        engine.destroy()
        dialog.dismiss()
    }

    private fun transcript(data: Bundle?) =
        data?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()

    override fun onResults(results: Bundle?) {
        if (recognizer == null || !dialog.isShowing) return
        val text = transcript(results)
        cancel()
        if (text.isNotEmpty()) onTranscript(text) else activity.toast(R.string.voice_retry)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val text = transcript(partialResults)
        if (text.isNotEmpty()) dialog.setMessage(text)
    }

    override fun onError(error: Int) {
        if (recognizer == null) return
        cancel()
        val message = when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_mic_permission
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.voice_network
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_retry
            else -> R.string.voice_service_missing
        }
        activity.toast(message, length = Toast.LENGTH_LONG)
    }

    override fun onReadyForSpeech(params: Bundle?) = dialog.setMessage(activity.getString(R.string.voice_speak))
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() {
        if (dialog.isShowing) dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).isEnabled = false
    }
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
