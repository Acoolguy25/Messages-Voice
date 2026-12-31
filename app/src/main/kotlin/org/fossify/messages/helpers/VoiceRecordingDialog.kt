package org.fossify.messages.helpers

import android.app.Activity
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.widget.Chronometer
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.fossify.commons.extensions.toast
import org.fossify.messages.R
import java.io.File

class VoiceRecordingDialog(
    private val activity: Activity,
    private val onRecorded: (Uri) -> Unit
) {
    private val timer = Chronometer(activity).apply {
        gravity = Gravity.CENTER
        textSize = 32f
    }
    private val dialog = AlertDialog.Builder(activity)
        .setTitle(R.string.voice_recording_active)
        .setView(timer)
        .setPositiveButton(R.string.voice_stop) { _, _ -> finish(keep = true) }
        .setNegativeButton(android.R.string.cancel, null)
        .setOnDismissListener { finish(keep = false) }
        .create()
    private var recorder: MediaRecorder? = null
    private var output: File? = null

    @Suppress("DEPRECATION")
    fun start(limitBytes: Long) {
        try {
            val directory = File(activity.cacheDir, "attachments").apply { mkdirs() }
            val file = File.createTempFile("voice-", ".m4a", directory)
            output = file
            AudioPlayerManager.release()
            val mic = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(activity) else MediaRecorder()
            recorder = mic
            mic.setAudioSource(MediaRecorder.AudioSource.MIC)
            mic.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mic.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mic.setAudioChannels(1)
            mic.setAudioSamplingRate(16000)
            mic.setAudioEncodingBitRate(24000)
            mic.setOutputFile(file.absolutePath)
            mic.setOnErrorListener { _, _, _ ->
                if (recorder === mic) {
                    cancel()
                    activity.toast(R.string.voice_recording_failed)
                }
            }
            mic.prepare()
            mic.start()
            timer.base = SystemClock.elapsedRealtime()
            // Leave space for the MP4 container and stop before the MMS size check.
            val seconds = if (limitBytes > 0) ((limitBytes - 16384) / 3200).coerceIn(1L, 600L) else 600L
            timer.setOnChronometerTickListener {
                if (SystemClock.elapsedRealtime() - timer.base >= seconds * 1000) {
                    finish(keep = true)
                }
            }
            dialog.show()
            dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            timer.start()
        } catch (_: Exception) {
            cancel()
            activity.toast(R.string.voice_recording_failed)
        }
    }

    fun cancel() = finish(keep = false)

    private fun finish(keep: Boolean) {
        val file = output ?: return
        output = null
        val mic = recorder
        recorder = null
        timer.stop()
        dialog.dismiss()
        val stopped = runCatching { mic?.stop() }.isSuccess
        runCatching { mic?.release() }
        if (!keep || !stopped || file.length() == 0L) {
            file.delete()
            if (keep) activity.toast(R.string.voice_recording_failed)
            return
        }
        onRecorded(FileProvider.getUriForFile(activity, "${activity.packageName}.provider", file))
    }
}
