package com.ottohsk.tones

import android.app.Application
import com.ottohsk.tones.audio.Speaker
import com.ottohsk.tones.data.Store

/** Holds what lives as long as the app: saved data and the speech engine. */
class TonesApp : Application() {
    val store by lazy { Store(this) }
    val speaker by lazy { Speaker(this) }
}
