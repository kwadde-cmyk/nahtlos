package de.jenz.nahtlos.automotive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoScreensTest {
    @Test
    fun gearOpensSettingsAndTheErrorActionOpensPairing() {
        assertEquals(AutoScreen.Settings, AutoNav.initial(openPairing = false).visible)
        assertEquals(AutoScreen.Pairing, AutoNav.initial(openPairing = true).visible)
    }

    @Test
    fun backFromPairingReturnsToSettingsAndThenLeaves() {
        val pairing = AutoNav.initial(openPairing = true)
        val settings = pairing.back()
        assertEquals(AutoScreen.Settings, settings?.visible)
        assertNull(settings?.back())
    }

    @Test
    fun walletScreenReturnsToSettingsAndStaysClosedWhileDriving() {
        val wallet = AutoNav.initial(openPairing = false).openWallet()
        assertEquals(AutoScreen.Wallet, wallet.visible)
        assertEquals(AutoScreen.Settings, wallet.back()?.visible)
        val locked = wallet.withDriving(true)
        assertEquals(AutoScreen.Locked, locked.visible)
        assertEquals(AutoScreen.Locked, locked.openWallet().visible)
        assertNull(locked.back())
    }

    @Test
    fun nostrScreenReturnsToSettingsAndStaysClosedWhileDriving() {
        val nostr = AutoNav.initial(openPairing = false).openNostr()
        assertEquals(AutoScreen.Nostr, nostr.visible)
        assertEquals(AutoScreen.Settings, nostr.back()?.visible)
        val locked = nostr.withDriving(true)
        assertEquals(AutoScreen.Locked, locked.visible)
        assertEquals(AutoScreen.Locked, locked.openNostr().visible)
    }

    @Test
    fun transferScreenReturnsToSettingsAndStaysClosedWhileDriving() {
        val transfer = AutoNav.initial(openPairing = false).openTransfer()
        assertEquals(AutoScreen.Transfer, transfer.visible)
        assertEquals(AutoScreen.Settings, transfer.back()?.visible)
        val locked = transfer.withDriving(true)
        assertEquals(AutoScreen.Locked, locked.visible)
        assertEquals(AutoScreen.Locked, locked.openTransfer().visible)
        assertNull(locked.back())
    }

    @Test
    fun drivingHidesPairingAndBackLeavesWithoutOpeningIt() {
        val locked = AutoNav.initial(openPairing = true).withDriving(true)
        assertEquals(AutoScreen.Locked, locked.visible)
        assertEquals(AutoScreen.Locked, locked.openPairing().visible)
        assertNull(locked.back())
        assertEquals(AutoScreen.Pairing, locked.withDriving(false).visible)
    }

    @Test
    fun actionRowFitsAPortraitScreenWithoutScrolling() {
        val volvo = AutoDrive.actionButtonWidthDp(rowDp = 480, count = 5)
        val wide = AutoDrive.actionButtonWidthDp(rowDp = 900, count = 5)
        assertTrue(volvo < AutoDrive.BUTTON_HEIGHT_DP)
        assertTrue(wide == AutoDrive.BUTTON_WIDTH_DP)
        val used = volvo * 5 + AutoDrive.ACTION_GAP_DP * 4
        assertTrue(used <= 480)
        val portrait = 682
        val cover = AutoDrive.coverEdgeDp(portrait, driving = false)
        assertTrue(AutoDrive.CHROME_WITHOUT_COVER_DP + cover <= portrait)
        assertEquals(AutoDrive.COVER_PARKED_DP, AutoDrive.coverEdgeDp(1100, driving = false))
        assertEquals(341, AutoDrive.coverHalfWidthDp(portrait))
        assertEquals(341, AutoDrive.portraitCoverEdgeDp(portrait, 1100))
        assertTrue(AutoDrive.portraitCoverEdgeDp(portrait, 500) < AutoDrive.coverHalfWidthDp(portrait))
        assertEquals(341, AutoDrive.portraitCoverEdgeDp(portrait, 800))
        assertTrue(AutoDrive.portraitCoverEdgeDp(portrait, 800) > (800 * 0.38f).toInt())
        val transportRow = portrait - 32 - AutoDrive.coverHalfWidthDp(portrait) - 12
        val transport = AutoDrive.transportButtonWidthDp(transportRow)
        assertTrue(transport * AutoDrive.TRANSPORT_COUNT + AutoDrive.TRANSPORT_GAP_DP * 2 <= transportRow)
        assertTrue(AutoDrive.transportButtonHeightDp(transport) >= AutoDrive.MIN_TOUCH_DP)
    }

    @Test
    fun driveTargetsStayLargeEnoughForTheCar() {
        assertTrue(AutoDrive.MIN_TOUCH_DP >= 76)
        assertTrue(AutoDrive.LABEL_SP >= 24)
        assertTrue(AutoDrive.TITLE_SP >= 32)
        assertTrue(AutoDrive.MENU_CARD_HEIGHT_DP >= 76)
        assertEquals(78, AutoDrive.MENU_CARD_HEIGHT_DP)
        assertTrue(AutoDrive.COMPACT_ACTION_HEIGHT_DP in 56..78)
    }

    @Test
    fun landscapeFollowsAvailableAreaWithoutASetting() {
        assertTrue(AutoDrive.landscapeLayout(1280f, 720f))
        assertTrue(AutoDrive.landscapeLayout(1408f, 792f))
        assertTrue(AutoDrive.landscapeLayout(1920f, 720f))
        assertTrue(AutoDrive.landscapeLayout(1920f, 1080f))
        assertFalse(AutoDrive.landscapeLayout(682f, 1100f))
        assertFalse(AutoDrive.landscapeLayout(800f, 800f))
        assertFalse(AutoDrive.landscapeLayout(960f, 850f))
        assertFalse(AutoDrive.landscapeLayout(1080f, 960f))
        assertFalse(AutoDrive.landscapeLayout(977.5f, 850f))
        assertFalse(AutoDrive.landscapeLayout(640f, 720f))
        assertFalse(AutoDrive.landscapeLayout(900f, 720f))
        assertFalse(AutoDrive.landscapeLayout(1007f, 720f))
        assertTrue(AutoDrive.landscapeLayout(1008f, 720f))
        assertFalse(AutoDrive.landscapeLayout(0f, 0f))
        assertEquals("Shownotes", AutoDrive.visibleMenu(null, landscape = true))
        assertNull(AutoDrive.visibleMenu(null, landscape = false))
        assertEquals("Kapitel", AutoDrive.visibleMenu("Kapitel", landscape = true))
        assertEquals("Kapitel", AutoDrive.nextMenu("Shownotes", "Kapitel", landscape = true))
        assertEquals("Kapitel", AutoDrive.nextMenu("Kapitel", "Kapitel", landscape = true))
        assertNull(AutoDrive.nextMenu("Kapitel", "Kapitel", landscape = false))
        assertEquals("Nostr", AutoDrive.nextMenu(null, "Nostr", landscape = false))
    }

    @Test
    fun mediaTemplatePointsAtThisAppsBrowser() {
        val component = MediaCenterExit.component("de.jenz.nahtlos.automotive")
        assertEquals(
            "de.jenz.nahtlos.automotive/de.jenz.nahtlos.core.playback.PodcastMediaLibraryService",
            component,
        )
        assertTrue(component.endsWith(MediaCenterExit.SERVICE_CLASS))
    }
}
