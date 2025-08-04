package dev.onelenyk.laas.audio

import java.util.concurrent.LinkedBlockingQueue

class AudioBuffer {

    private val buffer = LinkedBlockingQueue<ByteArray>()

    fun add(data: ByteArray) {
        buffer.add(data)
    }

    fun poll(): ByteArray? {
        return buffer.poll()
    }

    fun clear() {
        buffer.clear()
    }

    fun isEmpty(): Boolean {
        return buffer.isEmpty()
    }
}
