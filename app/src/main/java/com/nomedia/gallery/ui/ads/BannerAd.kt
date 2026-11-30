package com.nomedia.gallery.ui.ads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Ad settings, kept in one place so ads can be switched on without touching the screens.
 *
 * While [ENABLED] is false nothing is drawn and no space is reserved, so the app looks
 * exactly as it does today.
 */
object AdConfig {
    /** Flip to true once AdMob is set up and [BannerAdSlot] hosts a real AdView. */
    const val ENABLED = false

    /** Real banner unit id from the AdMob console (not the sample id). */
    const val BANNER_UNIT_ID = ""
}

/**
 * Slot for a small banner at the bottom of the browsing screens. It is deliberately left
 * out of the full-screen viewer.
 *
 * To turn it on later:
 * 1. Add the `com.google.android.gms:play-services-ads` dependency.
 * 2. Add the `com.google.android.gms.ads.APPLICATION_ID` meta-data and the INTERNET
 *    permission to the manifest (AdMob will not initialise without the app id).
 * 3. Fill in [AdConfig.BANNER_UNIT_ID], set [AdConfig.ENABLED] to true and replace the Box
 *    below with an AdView hosted in an AndroidView.
 */
@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    if (AdConfig.ENABLED) {
        // Placeholder space for a standard 320x50 banner until the AdView is wired up.
        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp),
        )
    }
}
