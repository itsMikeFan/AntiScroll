package io.github.itsmikefan.antiscroll.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.itsmikefan.antiscroll.Prefs
import io.github.itsmikefan.antiscroll.R

@Composable
fun ProtectionScreen(prefs: Prefs) {
    val reelsTab by prefs.observe { blockReelsTab }
    val other by prefs.observe { blockOtherReels }
    val dmSwipe by prefs.observe { blockDmSwipe }
    val feed by prefs.observe { coverFeedReels }
    SectionCard(stringResource(R.string.instagram), padded = false) {
        SwitchRow(stringResource(R.string.block_reels_tab), stringResource(R.string.block_reels_tab_body), reelsTab) { prefs.blockReelsTab = it }
        SwitchRow(stringResource(R.string.block_dm_swipe), stringResource(R.string.block_dm_swipe_body), dmSwipe) { prefs.blockDmSwipe = it }
        SwitchRow(stringResource(R.string.cover_feed_reels), stringResource(R.string.cover_feed_reels_body), feed) { prefs.coverFeedReels = it }
        SwitchRow(stringResource(R.string.block_other_reels), stringResource(R.string.block_other_reels_body), other) { prefs.blockOtherReels = it }
        Hint(stringResource(R.string.protection_always_allowed), Modifier.padding(horizontal = 16.dp))
    }
}
