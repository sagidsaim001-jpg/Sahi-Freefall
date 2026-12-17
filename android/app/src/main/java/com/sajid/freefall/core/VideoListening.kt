package com.sajid.freefall.core

/** The phrases that let Jarvis hear a playing video, and that end it. Input is CommandRouter.normalize output. */
object VideoListening {
    private val start = Regex(
        "(tum )?(video|movie)( ki (awaz|awaaz))? suno|suno (video|movie)( ki (awaz|awaaz))?|(tum )?suno (video|movie) ki (awaz|awaaz)|listen to (the |this )?video",
    )
    private val end = Regex(
        "(video|movie)( ki (awaz|awaaz))? (mat suno|suno band|sunna band)|stop listening to (the |this )?video",
    )

    fun starts(text: String) = start.matches(text)

    /** Found anywhere, because the video's own words surround the request. */
    fun ends(text: String) = end.containsMatchIn(text)
}
