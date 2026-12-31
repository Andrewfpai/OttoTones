package com.ottohsk.tones

import android.app.Application
import com.ottohsk.tones.audio.OfflineSpeech
import com.ottohsk.tones.audio.Speaker
import com.ottohsk.tones.data.Store

/** Holds what lives as long as the app: saved data, the voice and the offline recogniser. */
class TonesApp : Application() {
    val store by lazy { Store(this) }
    val speaker by lazy { Speaker(this) }
    val offline by lazy { OfflineSpeech(this) }
}
