package com.realsens1.apptime

/**
 * Rust-backed numeric helpers. The Kotlin fallback keeps local/debug builds usable
 * when native libraries have not been built yet.
 */
object NativeUsageCore {
    private val loaded: Boolean = try {
        System.loadLibrary("apptime_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    private external fun sumUsageMillisNative(values: LongArray): Long

    fun sumUsageMillis(values: LongArray): Long =
        if (loaded) sumUsageMillisNative(values) else values.sum()
}
