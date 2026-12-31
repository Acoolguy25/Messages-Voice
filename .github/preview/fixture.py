"""Inject sample speech callbacks into the disposable CI checkout only."""
from pathlib import Path

debug = Path("app/src/debug")
(debug / "AndroidManifest.xml").write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application>
        <activity android:name="org.fossify.messages.PreviewActivity" android:exported="true" />
    </application>
</manifest>""")
(debug / "java").mkdir(exist_ok=True)
(debug / "java/PreviewActivity.kt").write_text("""package org.fossify.messages

import android.app.Activity
import android.os.Bundle
import org.fossify.messages.helpers.DictationDialog

class PreviewActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.layout_thread_send_message_holder)
        window.decorView.post {
            val sent = mutableListOf<String>()
            for (scenario in listOf("cancel", "empty", "paused", "active")) {
                val popup = DictationDialog(this, if (scenario == "active") "Earlier." else "") { sent.add(it) }
                popup.start()
                popup.exercise(scenario)
            }
            check(sent == listOf("Final words", "Earlier. Final words")) { "Unexpected sends: $sent" }
            DictationDialog(this) { text ->
                findViewById<android.widget.TextView>(R.id.transcript).text = text
                findViewById<android.view.View>(R.id.transcript_holder).visibility = android.view.View.VISIBLE
            }.start()
        }
    }
}
""")
p = Path("app/src/main/kotlin/org/fossify/messages/helpers/DictationDialog.kt")
source = p.read_text()
a = source.index("            if (!SpeechRecognizer.isRecognitionAvailable")
b = source.index("            AudioPlayerManager.release()", a)
source = source[:a] + source[b:]
a = source.index("            engine.startListening(")
b = source.index("        } catch", a)
source = source[:a] + """            val sample = Listener(engine)
            sample.onReadyForSpeech(null)
            sample.onRmsChanged(8f)
            for (phrase in listOf("I am", "I’m on my way. See you in ten minutes.")) {
                sample.onPartialResults(Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(phrase))
                })
            }
""" + source[b:]
source = source.replace("recognizer?.stopListening()", "supplyFinal()")
source = source.replace("    private fun stop() {", """    private var emptyResult = false
    private fun supplyFinal() {
        val engine = checkNotNull(recognizer)
        Listener(engine).onResults(Bundle().apply {
            val words = if (emptyResult) "" else "Final words"
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(words))
        })
    }

    fun exercise(scenario: String) {
        if (scenario == "cancel") {
            ui.discard.performClick()
            return
        }
        if (scenario == "empty") {
            partial = ""
            emptyResult = true
        }
        if (scenario == "paused") supplyFinal()
        ui.done.performClick()
        ui.done.performClick()
    }

    private fun stop() {""")
p.write_text(source)
