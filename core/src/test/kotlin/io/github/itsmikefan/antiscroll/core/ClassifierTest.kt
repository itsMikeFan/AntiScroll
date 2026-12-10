package io.github.itsmikefan.antiscroll.core

import java.io.File
import kotlin.test.*

class ClassifierTest {
    private val rulesDir = File(System.getProperty("rulesDir"))
    private val rules = Rules.parse(File(rulesDir, "rules.json").readText())
    private val ig = "com.instagram.android"
    private var now = 0L
    private val classifier = Classifier(rules) { now }

    private fun golden(screen: String) = File(rulesDir, "golden/$ig").listFiles()!!
        .first { it.name.startsWith("${screen}__") }.let { ScreenDump.fromJson(it.readText()) }

    private val reelViewer = TreeQuery(UiNode(children = listOf(UiNode(id = "$ig:id/clips_viewer_view_pager"))), ig)
    private val profile = golden("UNKNOWN").query()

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
    fun reelOpenedFromDmThreadIsAllowedAndStaysSoWhileWatching() {
        see(golden("DIRECT_THREAD").query())
        assertEquals("REEL_VIEWER_FROM_DM", see(reelViewer))
        assertEquals("REEL_VIEWER_FROM_DM", see(reelViewer, 60_000))
    }

    @Test
    fun briefUnknownTransitionDoesNotLoseDmContext() {
        see(golden("DIRECT_THREAD").query())
        see(TreeQuery(UiNode(), ig), forMs = 300)
        assertEquals("REEL_VIEWER_FROM_DM", see(reelViewer))
    }

    @Test
    fun reelFromHomeOrFromAProfileVisitedAfterTheDmIsBlocked() {
        see(golden("HOME_FEED").query())
        assertEquals("REEL_VIEWER_OTHER", see(reelViewer))

        see(golden("DIRECT_THREAD").query())
        see(reelViewer)
        see(profile, forMs = 5000) // tapped the creator, browsed their profile
        assertEquals("REEL_VIEWER_OTHER", see(reelViewer))
    }

    @Test
    fun unknownAppAndEmptyScreenFailOpen() {
        assertEquals(UNKNOWN, Classifier(rules).classify(TreeQuery(UiNode(), "com.other"), 0).screen)
        assertEquals(UNKNOWN, Classifier(rules).classify(TreeQuery(UiNode(), ig), 0).screen)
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
                {"type":"description","values":["Reels"],"selected":true,"weight":1}]}]}}}""",
        )
        assertEquals(listOf("p:id/home"), r.apps["p"]!!.homeTab.ids)
        val tree = UiNode(desc = "reels", selected = true)
        assertEquals("S", Classifier(r).classify(TreeQuery(tree, "p", "com.x.ClipsActivity"), 0).screen)
        assertEquals(UNKNOWN, Classifier(r).classify(TreeQuery(tree, "p", "com.x.Main"), 0).screen)
    }

    @Test
    fun dumpRoundTrips() {
        val d = golden("REELS_TAB")
        assertEquals(d, ScreenDump.fromJson(d.toJson()))
    }

    @Test
    fun releaseVersionComparison() {
        assertTrue(Versions.isNewer("v0.1.12", "0.1.9"))
        assertTrue(Versions.isNewer("v1.0", "0.9.9-dev"))
        assertFalse(Versions.isNewer("v0.1.9", "0.1.9"))
        assertFalse(Versions.isNewer("v0.1.8", "0.1.9"))
        assertFalse(Versions.isNewer("nightly", "0.1.9"))
    }
}
