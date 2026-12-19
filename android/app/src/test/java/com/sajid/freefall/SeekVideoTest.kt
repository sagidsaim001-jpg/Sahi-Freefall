package com.sajid.freefall

import com.sajid.freefall.core.CommandRouter
import com.sajid.freefall.core.LocalCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekVideoTest {
    private fun run(text: String) = CommandRouter.route(text) as? LocalCommand.Run

    @Test fun tenSecondsForwardAndBack() {
        val f = run("10 second aage karo")!!
        assertEquals("seek_video", f.tool)
        assertEquals("forward", f.args["direction"])
        assertEquals(10, f.args["seconds"])
        val b = run("20 seconds peeche karo")!!
        assertEquals("back", b.args["direction"])
        assertEquals(20, b.args["seconds"])
    }

    @Test fun bareVideoPhrases() {
        assertEquals("forward", run("video aage karo")!!.args["direction"])
        assertEquals("back", run("video peeche karo")!!.args["direction"])
    }

    @Test fun plainBackStillMeansAndroidBack() {
        assertEquals("press_back", run("peeche jao")!!.tool)
        assertTrue(run("1 second aage karo") == null || run("1 second aage karo")!!.tool != "seek_video")
    }
}
