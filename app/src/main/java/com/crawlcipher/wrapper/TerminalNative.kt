package com.crawlcipher.wrapper

object TerminalNative {
    init {
        System.loadLibrary("crawlcipher_term")
    }

    external fun nativeCreate(columns: Int, rows: Int): Long
    external fun nativeAdvance(handle: Long, bytes: ByteArray, offset: Int, length: Int)
    external fun nativeResize(handle: Long, columns: Int, rows: Int)
    external fun nativeCells(handle: Long): IntArray?
    external fun nativeDestroy(handle: Long)
}
