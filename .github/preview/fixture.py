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
            val preview = DictationDialog(this) { text ->
                findViewById<android.widget.TextView>(R.id.transcript).text = text
                findViewById<android.view.View>(R.id.transcript_holder).visibility = android.view.View.VISIBLE
            }
            preview.start()
            preview.awaitFocus()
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
    fun awaitFocus() {
        ui.root.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            if (focused) ui.root.postOnAnimation { android.util.Log.i("InboxTest", "preview-ready") }
        }
    }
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

# Only the emulator build contains this test activity.
manifest = debug / "AndroidManifest.xml"
manifest.write_text(manifest.read_text().replace("</application>", """
        <activity android:name="org.fossify.messages.InboxCheckActivity" android:exported="true" />
    </application>"""))
(debug / "java/InboxCheckActivity.kt").write_text("""package org.fossify.messages

import android.app.Activity
import android.app.NotificationManager
import android.os.Bundle
import android.util.Log
import org.fossify.messages.extensions.*

class InboxCheckActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Thread {
            val manager = getSystemService(NotificationManager::class.java)
            val id = getThreadId("5551234567")
            config.keepConversationsArchived = true
            for (index in 1..3) {
                Log.i("InboxTest", "ready-$index")
                val end = android.os.SystemClock.elapsedRealtime() + 30000L
                while (true) {
                    val conv = conversationsDB.getConversationWithThreadId(id)
                    val notified = manager.activeNotifications.any { it.id == id.hashCode() }
                    if (conv != null && conv.snippet == "incoming$index" && !conv.isArchived &&
                        notified && getConversations(id).firstOrNull()?.isArchived == false) break
                    check(android.os.SystemClock.elapsedRealtime() < end) {
                        "Inbox timeout: round=$index, cached=$conv, notified=$notified"
                    }
                    Thread.sleep(150)
                }
                manager.cancel(id.hashCode())
                updateConversationArchivedStatus(id, true)
                check(conversationsDB.getConversationWithThreadId(id)?.isArchived == true)
                check(getConversations(id).firstOrNull()?.isArchived == true)
            }
            Log.i("InboxTest", "passed")
        }.start()
    }
}
""")
