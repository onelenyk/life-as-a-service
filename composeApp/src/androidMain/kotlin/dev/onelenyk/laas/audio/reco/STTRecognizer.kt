package dev.onelenyk.laas.audio.reco

interface STTRecognizer {
    /**
     * If true, the recognizer expects audio data to be pushed via [acceptWaveForm].
     * The [VoiceInteractionManager] should keep the AudioRecorder active.
     *
     * If false, the recognizer manages the microphone internally (exclusive access).
     * The [VoiceInteractionManager] must stop the AudioRecorder before starting this recognizer.
     */
    val isStreamBased: Boolean

    fun startRecognition(): Boolean
    fun stopRecognition()
    
    /**
     * Pushes audio data to the recognizer. 
     * Only used if [isStreamBased] is true.
     */
    fun acceptWaveForm(buffer: ShortArray)
    
    fun destroy()

    fun setResultListener(listener: (String) -> Unit)
    fun setPartialResultListener(listener: (String) -> Unit)
    fun setErrorListener(listener: (String) -> Unit)
    fun setModelLoadingProgressListener(listener: ((Float, String) -> Unit)?)
}
