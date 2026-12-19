package com.sajid.freefall.core

/** Which ear hears the user. A TV uses Android's speech recogniser even online, like the Saji Voice app that works there. */
object TvListening {
    fun usesRecogniser(tv: Boolean, offline: Boolean) = tv || offline

    /** Only a phone that is offline needs the on-device recogniser; a TV that is online uses the normal one. */
    fun onDeviceOnly(offline: Boolean) = offline
}
