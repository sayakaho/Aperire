package com.dollchestra.aperire.testutil

import android.os.Looper
import org.robolectric.Shadows

/**
 * Drains the Robolectric main looper until [predicate] holds, polling every 10ms.
 *
 * ViewModels here drive work through the paused main looper plus real IO coroutines,
 * so a deterministic advance-clock is not available; this polls wall-clock until the
 * observable state settles and fails loudly on timeout instead of silently passing.
 */
fun pumpUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    val deadline = System.nanoTime() + timeoutMs * 1_000_000L
    while (!predicate() && System.nanoTime() < deadline) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(10)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    if (!predicate()) {
        throw AssertionError("Condition was not satisfied within ${timeoutMs}ms")
    }
}
