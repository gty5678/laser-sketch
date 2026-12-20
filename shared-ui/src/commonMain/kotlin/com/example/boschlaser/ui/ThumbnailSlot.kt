package com.example.boschlaser.ui

/** Latest-wins slot for asynchronous thumbnails; a late result from an older request is dropped. */
class ThumbnailSlot<T> {
    private var request = 0L
    private var value: T? = null

    fun current(): T? = value

    fun start(): Long = ++request

    fun complete(token: Long, result: T?): Boolean {
        if (token != request) return false
        value = result
        return true
    }

    fun clear() {
        request++
        value = null
    }
}
