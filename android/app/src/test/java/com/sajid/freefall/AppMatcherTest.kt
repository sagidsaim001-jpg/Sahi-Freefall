package com.sajid.freefall

import com.sajid.freefall.core.AppInfo
import com.sajid.freefall.core.AppMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMatcherTest {
    private val apps = listOf(
        AppInfo("YouTube for Android TV", "com.google.android.youtube.tv"),
        AppInfo("Netflix", "com.netflix.ninja"),
        AppInfo("Google Play Store", "com.android.vending"),
        AppInfo("Chrome", "com.android.chrome"),
        AppInfo("Claude", "com.anthropic.claude"),
        AppInfo("MX Player", "com.mxtech.videoplayer.ad"),
    )

    @Test fun youtubeMatchesTvLauncherLabel() {
        assertEquals("com.google.android.youtube.tv", AppMatcher.match("YouTube", apps).first().packageName)
    }

    @Test fun spacedAndAppSuffixedNamesAreNormalized() {
        assertEquals("com.google.android.youtube.tv", AppMatcher.match("you tube app", apps).first().packageName)
    }

    @Test fun playStoreAliasMatches() {
        assertEquals("com.android.vending", AppMatcher.match("Play Store", apps).first().packageName)
    }

    @Test fun browserAliasMatchesChrome() {
        assertEquals("com.android.chrome", AppMatcher.match("browser", apps).first().packageName)
    }

    @Test fun phoneticNameMatchesClaudeFromCloud() {
        assertEquals("com.anthropic.claude", AppMatcher.match("cloud", apps).single().packageName)
    }

    @Test fun spacedMxPlayerNameMatches() {
        assertEquals("com.mxtech.videoplayer.ad", AppMatcher.match("max player", apps).single().packageName)
    }

    @Test fun unknownAppDoesNotPickAnUnrelatedApp() {
        assertTrue(AppMatcher.match("uninstalled random app", apps).isEmpty())
    }
}
