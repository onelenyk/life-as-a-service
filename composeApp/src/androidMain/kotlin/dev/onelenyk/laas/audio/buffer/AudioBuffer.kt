package dev.onelenyk.laas.audio.buffer

import java.util.concurrent.ConcurrentLinkedQueue

class AudioBuffer(private val capacity: Int) {
    private val buffer: ConcurrentLinkedQueue<ShortArray> = ConcurrentLinkedQueue()
    private var currentSize: Int = 0

    @Synchronized
    fun write(data: ShortArray) {
        if (currentSize + data.size > capacity) {
            // Remove oldest data to make space
            while (currentSize + data.size > capacity && buffer.isNotEmpty()) {
                currentSize -= buffer.poll().size
            }
        }
        buffer.offer(data)
        currentSize += data.size
    }

    @Synchronized
    fun readAllAndClear(): ShortArray {
        if (buffer.isEmpty()) {
            return shortArrayOf()
        }
        val result = ShortArray(currentSize)
        var offset = 0
        while (buffer.isNotEmpty()) {
            val data = buffer.poll()
            if (data != null) {
                System.arraycopy(data, 0, result, offset, data.size)
            }
            if (data != null) {
                offset += data.size
            }
        }
        currentSize = 0
        return result
    }

    @Synchronized
    fun isEmpty(): Boolean = buffer.isEmpty()

    @Synchronized
    fun size(): Int = currentSize
}
