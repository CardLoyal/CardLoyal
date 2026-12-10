package com.dokar.chiptextfield

import androidx.compose.runtime.withFrameNanos

/**
 * Suspends until the next frame is rendered.
 *
 * Форк: в оригинале это `expect/actual` (на Android — `kotlinx.coroutines.android.awaitFrame`).
 * В локальном одноплатформенном форке используется одна реализация на `withFrameNanos`,
 * чтобы модулю не требовалась зависимость на kotlinx-coroutines-android.
 */
internal suspend fun awaitFrame() {
    withFrameNanos { }
}
