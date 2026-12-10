package com.srh.helper.speech

import srh.speech.SpeechScorer
import java.io.File

/** Used while android/app/libs has no sherpa-onnx AAR: the app still builds, and Speech check says what is missing. */
object Engine {
    const val AVAILABLE = false
    @Suppress("UNUSED_PARAMETER") fun create(modelDir: File): SpeechScorer = error("sherpa-onnx AAR not installed")
}
