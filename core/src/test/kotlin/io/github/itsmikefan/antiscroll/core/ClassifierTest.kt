package io.github.itsmikefan.antiscroll.core

import java.io.File
import kotlin.test.*

class ClassifierTest {
    private val rulesDir = File(System.getProperty("rulesDir"))
    private val rules = Rules.parse(File(rulesDir, "rules.json").readText())
    private val ig = "com.instagram.android"
    private var now = 0L
    private val classifier = Classifier(rules) { now }

    private fun golden(screen: String, name: String = "") = File(rulesDir, "golden/$ig").listFiles()!!
        .filter { it.name.startsWith("${screen}__") && name in it.name }.minBy { it.name }
        .let { ScreenDump.fromJson(it.readText()) }

    private val reelViewer = TreeQuery(UiNode(children = listOf(UiNode(id = "$ig:id/clips_viewer_view_pager"))), ig)
    private val profile = golden("PROFILE", "synthetic-profile.json").query()
    private val thread = golden("DIRECT_THREAD", "device").query()
    private val friendReel = golden("REEL_VIEWER_FROM_DM", "device").query()
    private val swipedReel = ScreenDump.fromJson(File(rulesDir, "sequences/$ig/dm-reel-swiped-to-next.json").readText()).query()

    private fun see(q: UiQuery, forMs: Long = 3000): String =
        classifier.classify(q, 0).screen.also { now += forMs }

    @Test
    fun everyGoldenDumpClassifiesAsItsLabel() {
        val files = File(rulesDir, "golden").walk().filter { it.isFile && it.extension == "json" }.toList()
        assertTrue(files.isNotEmpty())
        for (f in files) {
            val dump = ScreenDump.fromJson(f.readText())
            val expected = f.name.substringBefore("__")
            // Fresh classifier per dump: single screens must not depend on history.
            assertEquals(expected, Classifier(rules).classify(dump.query(), dump.versionCode).screen, f.name)
        }
    }

    @Test
    fun friendsReelPlaysAndTheReelsAfterItAreCaught() {
        assertEquals("DIRECT_THREAD", see(thread))
        assertEquals("REEL_VIEWER_FROM_DM", see(friendReel, 60_000))
        assertEquals("REEL_VIEWER_DM_NEXT", see(swipedReel))
        assertEquals("REEL_VIEWER_DM_NEXT", see(swipedReel)) // and the one after that
        assertEquals("REEL_VIEWER_FROM_DM", see(friendReel)) // swiping back up is fine
    }

    @Test
    fun briefUnknownTransitionDoesNotLoseDmContext() {
        see(friendReel)
        see(TreeQuery(UiNode(), ig), forMs = 300)
        assertEquals("REEL_VIEWER_DM_NEXT", see(swipedReel))
    }

    @Test
    fun aReelWithoutTheReplyBarRightAfterTheChatIsNotTreatedAsSwiped() {
        // e.g. the friend's reel's first frame, before its reply bar appears: must not be sent back.
        see(thread)
        assertEquals("REEL_VIEWER_OTHER", see(swipedReel))
    }

    @Test
    fun reelFromHomeOrFromAProfileVisitedAfterTheDmIsBlocked() {
        see(golden("HOME_FEED").query())
        assertEquals("REEL_VIEWER_OTHER", see(reelViewer))

        see(thread)
        see(friendReel)
        see(profile, forMs = 5000) // tapped the creator, browsed their profile
        assertEquals("REEL_VIEWER_OTHER", see(reelViewer))
    }

    @Test
    fun unknownAppAndEmptyScreenFailOpen() {
        assertEquals(UNKNOWN, Classifier(rules).classify(TreeQuery(UiNode(), "com.other"), 0).screen)
        assertEquals(UNKNOWN, Classifier(rules).classify(TreeQuery(UiNode(), ig), 0).screen)
    }

    @Test
    fun offScreenReelsPagerIsNeverEvidence() {
        // Instagram keeps the Reels tab's views alive after you leave it; 0.1.2 bounced Messages because of that.
        val hidden = UiNode(children = listOf(UiNode(visible = false, children = listOf(UiNode(id = "$ig:id/clips_viewer_view_pager")))))
        assertEquals(UNKNOWN, Classifier(rules).classify(TreeQuery(hidden, ig), 0).screen)
    }

    @Test
    fun descriptionSignalsMustBeScopedToAContainer() {
        assertFailsWith<IllegalArgumentException> {
            Rules.parse("""{"schema":1,"apps":{"p":{"screens":[{"screen":"S","threshold":1,"signals":[{"type":"description","values":["Reels"],"weight":1}]}]}}}""")
        }
    }

    @Test
    fun versionGating() {
        val r = Rules.parse(
            """{"schema":1,"apps":{"p":{"screens":[
              {"screen":"NEW","threshold":1,"minVersionCode":100,"signals":[{"type":"viewId","ids":["x"],"weight":1}]},
              {"screen":"OLD","threshold":1,"maxVersionCode":99,"signals":[{"type":"viewId","ids":["x"],"weight":1}]}]}}}""",
        )
        val q = TreeQuery(UiNode(id = "p:id/x"), "p")
        assertEquals("OLD", Classifier(r).classify(q, 50).screen)
        assertEquals("NEW", Classifier(r).classify(q, 150).screen)
    }

    @Test
    fun windowClassAndDescriptionSignals() {
        val r = Rules.parse(
            """{"schema":1,"apps":{"p":{"homeTab":{"ids":["home"]},"screens":[
              {"screen":"S","threshold":2,"signals":[
                {"type":"windowClass","contains":["ClipsActivity"],"weight":1},
                {"type":"description","values":["Reels"],"selected":true,"within":["nav"],"weight":1}]}]}}}""",
        )
        assertEquals(listOf("p:id/home"), r.apps["p"]!!.homeTab.ids)
        val inNav = UiNode(id = "p:id/nav", children = listOf(UiNode(desc = "reels", selected = true)))
        assertEquals("S", Classifier(r).classify(TreeQuery(inNav, "p", "com.x.ClipsActivity"), 0).screen)
        assertEquals(UNKNOWN, Classifier(r).classify(TreeQuery(inNav, "p", "com.x.Main"), 0).screen)
        val outsideNav = UiNode(children = listOf(UiNode(desc = "reels", selected = true)))
        assertEquals(UNKNOWN, Classifier(r).classify(TreeQuery(outsideNav, "p", "com.x.ClipsActivity"), 0).screen)
    }

    @Test
    fun textSignalsMatchLabelsInTheirScreenRegionOnly() {
        val r = Rules.parse(
            """{"schema":1,"apps":{"t":{"screens":[
              {"screen":"FEED","threshold":2,"signals":[
                {"type":"text","values":["Home"],"selected":true,"bottomFraction":0.15,"weight":1},
                {"type":"text","values":["For You"],"topFraction":0.2,"weight":1}]}]}}}""",
        )
        fun screen(vararg kids: UiNode) = TreeQuery(UiNode(bounds = listOf(0, 0, 1000, 2000), children = kids.toList()), "t")
        val home = UiNode(text = "Home", selected = true, bounds = listOf(0, 1900, 200, 2000))
        val forYou = UiNode(text = "for you", bounds = listOf(500, 100, 700, 150))
        assertEquals("FEED", Classifier(r).classify(screen(home, forYou), 0).screen)
        // "For You" in a caption halfway down the screen is not the feed tab.
        val caption = UiNode(text = "For You", bounds = listOf(0, 1000, 500, 1050))
        assertEquals(UNKNOWN, Classifier(r).classify(screen(home, caption), 0).screen)
        assertEquals(UNKNOWN, Classifier(r).classify(screen(home.copy(selected = false), forYou), 0).screen)
        assertFailsWith<IllegalArgumentException> {
            Rules.parse("""{"schema":1,"apps":{"p":{"screens":[{"screen":"S","threshold":1,"signals":[{"type":"text","values":["Home"],"weight":1}]}]}}}""")
        }
    }

    @Test
    fun historyIsKeptPerApp() {
        see(thread)
        see(friendReel)
        // A TikTok screen in between must not hide the Instagram history, and vice versa.
        see(TreeQuery(UiNode(), "com.zhiliaoapp.musically"), forMs = 5000)
        assertEquals("REEL_VIEWER_DM_NEXT", see(swipedReel))
        assertEquals(listOf(UNKNOWN), classifier.recent("com.zhiliaoapp.musically"))
    }

    @Test
    fun tiktokIsWatchedButNothingIsBlockedYet() {
        for (pkg in listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")) {
            assertTrue(pkg in rules.apps, pkg)
            val tabs = UiNode(bounds = listOf(0, 0, 1000, 2000), children = listOf(UiNode(text = "For You", bounds = listOf(0, 100, 200, 150))))
            assertEquals(UNKNOWN, Classifier(rules).classify(TreeQuery(tabs, pkg), 0).screen)
        }
    }

    @Test
    fun dumpsKeepOnlyShortLabelsInTheTabStrips() {
        assertTrue(DumpLabels.keep("For You", top = 100, bottom = 150, screenHeight = 2000))
        assertTrue(DumpLabels.keep("Inbox", top = 1900, bottom = 2000, screenHeight = 2000))
        assertFalse(DumpLabels.keep("see you at 8", top = 1000, bottom = 1050, screenHeight = 2000))
        assertFalse(DumpLabels.keep("a long message typed in the composer box", top = 1900, bottom = 2000, screenHeight = 2000))
        val withText = UiNode(text = "Inbox", bounds = listOf(0, 1900, 100, 2000))
        val d = ScreenDump("com.zhiliaoapp.musically", 1, null, null, UiNode(children = listOf(withText)))
        assertEquals(d, ScreenDump.fromJson(d.toJson()))
    }

    @Test
    fun dumpRoundTrips() {
        val d = golden("REELS_TAB")
        assertEquals(d, ScreenDump.fromJson(d.toJson()))
    }

    @Test
    fun versionCodeComesFromTheTagsLastNumber() {
        assertEquals(12, Versions.versionCodeFromTag("v0.1.12"))
        assertEquals(null, Versions.versionCodeFromTag("nightly"))
    }
}
