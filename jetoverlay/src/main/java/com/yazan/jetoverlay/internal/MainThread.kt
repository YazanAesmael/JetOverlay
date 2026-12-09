package com.yazan.jetoverlay.internal

import android.os.Looper

/** Window and service state is only touched on the main thread; this makes a violation fail loudly. */
internal fun checkMainThread() {
    check(Looper.getMainLooper().isCurrentThread) {
        "JetOverlay window work must run on the main thread, was ${Thread.currentThread().name}"
    }
}
