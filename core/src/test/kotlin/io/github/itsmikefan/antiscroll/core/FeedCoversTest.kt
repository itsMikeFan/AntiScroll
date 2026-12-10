package io.github.itsmikefan.antiscroll.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedCoversTest {
    private val rulesDir = File(System.getProperty("rulesDir"))
    private val covers = Rules.parse(File(rulesDir, "rules.json").readText()).apps.getValue(IG).feedCovers!!

    private fun rects(name: String, screen: String = "HOME_FEED") =
        covers.rects(screen, ScreenDump.fromJson(File(rulesDir, "golden/$IG/HOME_FEED__device-ig386421837$name.json").readText()).query())

    @Test
    fun coversEachReelAndStopsAtTheNavBar() {
        // A reel above, a reel below running into the nav bar (top 2101); the photo post between them is left alone.
        assertEquals(listOf(listOf(0, 112, 1080, 1152), listOf(0, 1453, 1080, 2101)), rects("-reel-and-photo"))
        assertEquals(listOf(listOf(0, 402, 1080, 2101)), rects("-reel-playing"))
    }

    @Test
    fun followsAReelHalfOffScreenAndLeavesThePhotoBelowIt() =
        assertEquals(listOf(listOf(0, 112, 1080, 686)), rects("-reel-half-off"))

    @Test
    fun photoAndCarouselPostsAreNeverCovered() = assertEquals(emptyList(), rects(""))

    @Test
    fun onlyOnTheScreensItIsFor() = assertEquals(emptyList(), rects("-reel-playing", screen = "PROFILE"))

    private companion object { const val IG = "com.instagram.android" }
}
