package com.devsneha.echoboard

import android.annotation.SuppressLint
import android.inputmethodservice.InputMethodService
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

class VoiceKeyboardService : InputMethodService() {

    private var recorder: MediaRecorder? = null
    private lateinit var audioFile: File
    private lateinit var recordButton: Button

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val view = LayoutInflater.from(this).inflate(R.layout.keyboard_view, null)
        recordButton = view.findViewById(R.id.recordButton)

        recordButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startRecording()
                    recordButton.text = "🎙️ Recording..."
                }
                MotionEvent.ACTION_UP -> {
                    stopRecording()
                    recordButton.text = "⏳ Processing..."
                    sendAudioToWhisper()
                }
            }
            true
        }
        return view
    }

    private fun startRecording() {
        audioFile = File(externalCacheDir, "voice_input.m4a")
        if (audioFile.exists()) audioFile.delete()

        recorder = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(audioFile.absolutePath)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            prepare()
            start()
        }
    }

    private fun stopRecording() {
        try {
            recorder?.stop()
        } catch (e: RuntimeException) {
            e.printStackTrace()
            if (::audioFile.isInitialized && audioFile.exists()) {
                audioFile.delete()
            }
        } finally {
            recorder?.release()
            recorder = null
        }
    }

    private fun sendAudioToWhisper() {
        if (!::audioFile.isInitialized || !audioFile.exists()) {
            recordButton.text = "⚠️ No audio"
            return
        }

        val requestFile = audioFile.asRequestBody("audio/m4a".toMediaTypeOrNull())
        val body = MultipartBody.Part.createFormData("file", audioFile.name, requestFile)
        val model = "whisper-large-v3".toRequestBody("text/plain".toMediaTypeOrNull())

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val response = ApiClient.instance.transcribe(
                    apiKey = "Bearer ${BuildConfig.GROQ_API_KEY}",
                    file = body,
                    model = model
                )
                withContext(Dispatchers.Main) {
                    currentInputConnection?.commitText(response.text, 1)
                    recordButton.text = "🎤 Hold to Speak"
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    recordButton.text = "❌ Error, try again"
                }
            }
        }
    }
}
