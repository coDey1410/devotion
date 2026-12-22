package com.bibletounlock.app.speech

/** A voice that speaks one text at a time. All calls and callbacks happen on the main thread. */
interface SpeechEngine {
    interface Listener {
        fun onStart(id: String)
        /** The word at [offset] of the current text is about to be spoken. Not every voice reports this. */
        fun onWord(id: String, offset: Int)
        fun onDone(id: String)
        fun onError(id: String)
        /** Another app needs the speaker, or headphones were unplugged. */
        fun onInterrupted()
    }

    /** Connects to the voice; [onReady] receives false if there is no usable English voice. May be called again. */
    fun prepare(listener: Listener, onReady: (Boolean) -> Unit)
    /** Replaces whatever is being spoken. Returns false if it could not start. */
    fun speak(id: String, text: String, rate: Float): Boolean
    fun stop()
    fun release()
}
