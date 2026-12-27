package de.jenz.nahtlos.automotive

/** Touch-Ziele und Schrift der Wiedergabe. AAOS verlangt mindestens 76 dp. */
object AutoDrive {
    const val MIN_TOUCH_DP = 84
    const val BUTTON_WIDTH_DP = 120
    const val BUTTON_HEIGHT_DP = 152
    const val LABEL_SP = 26
    const val TITLE_SP = 32
    const val BODY_SP = 24
    const val ACTION_GAP_DP = 10
    const val COVER_PARKED_DP = 200
    const val COVER_DRIVING_DP = 180
    const val COVER_MIN_DP = 72
    const val COVER_WIDTH_FRACTION = 0.5f
    const val TRANSPORT_GAP_DP = 8
    const val TRANSPORT_COUNT = 3

    /** Halbhohe Menütasten im Hoch- und Querformat. Bleibt über dem AAOS-Minimum von 76 dp. */
    const val MENU_CARD_HEIGHT_DP = 78

    /** Kompakte Aktionstasten wie Senden, Like und Zap. */
    const val COMPACT_ACTION_HEIGHT_DP = 64

    /**
     * Platz für Titel, Zeiten, Transport und die Aktionsreihe, ohne Cover.
     * Bewusst großzügig, damit die Reihe auch mit Schriftmetrik auf dem Bildschirm bleibt.
     */
    const val CHROME_WITHOUT_COVER_DP = 600

    /** Breite einer Taste in der Aktionsreihe. Oben gedeckelt, damit sie schmal bleibt, und so weit verkleinert, dass die Reihe ohne Scrollen passt. */
    fun actionButtonWidthDp(rowDp: Int, count: Int, gapDp: Int = ACTION_GAP_DP, maxDp: Int = BUTTON_WIDTH_DP): Int {
        if (count <= 0 || rowDp <= 0) return maxDp
        val gaps = gapDp * (count - 1).coerceAtLeast(0)
        val share = (rowDp - gaps) / count
        return share.coerceAtMost(maxDp).coerceAtLeast(1)
    }

    /** Cover nur so hoch, dass Transport und Aktionsreihe im Hochformat ohne Scrollen bleiben. */
    fun coverEdgeDp(viewportHeightDp: Int, driving: Boolean): Int {
        val cap = if (driving) COVER_DRIVING_DP else COVER_PARKED_DP
        if (viewportHeightDp <= 0) return cap
        return (viewportHeightDp - CHROME_WITHOUT_COVER_DP).coerceIn(COVER_MIN_DP, cap)
    }

    /** Quadratisches Cover über die halbe Bildschirmbreite, ohne festen dp-Deckel. */
    fun coverHalfWidthDp(screenWidthDp: Int): Int {
        if (screenWidthDp <= 0) return COVER_MIN_DP
        return (screenWidthDp * COVER_WIDTH_FRACTION).toInt().coerceAtLeast(1)
    }

    /**
     * Hochformat: Cover möglichst über die halbe Breite.
     * Die Höhe bleibt so, dass Titel, Transport, Scrollbereich und die 78-dp-Menütasten Platz behalten.
     */
    fun portraitCoverEdgeDp(screenWidthDp: Int, screenHeightDp: Int): Int {
        val half = coverHalfWidthDp(screenWidthDp)
        if (screenHeightDp <= 0) return half
        val reserved = 56 + 28 + 18 + 12 + MENU_CARD_HEIGHT_DP + 24 + 96
        val byHeight = (screenHeightDp - reserved).coerceAtLeast(COVER_MIN_DP)
        return minOf(half, byHeight)
    }

    /** Breite einer Transport-Taste, damit Skip / Play / Skip in der Restspalte ohne Scrollen sitzen. */
    fun transportButtonWidthDp(rowDp: Int, count: Int = TRANSPORT_COUNT, gapDp: Int = TRANSPORT_GAP_DP): Int {
        if (count <= 0 || rowDp <= 0) return MIN_TOUCH_DP
        val gaps = gapDp * (count - 1).coerceAtLeast(0)
        val share = (rowDp - gaps) / count
        return share.coerceAtLeast(1)
    }

    fun transportButtonHeightDp(buttonWidthDp: Int): Int =
        buttonWidthDp.coerceIn(MIN_TOUCH_DP, BUTTON_HEIGHT_DP)

    /**
     * Querformat erst, wenn die App-Fläche klar breiter als hoch ist.
     * Hochformat-AAOS wie der Volvo XC90 bleibt nach Statusleiste, Dock und Klimaleiste
     * oft quadratisch oder nur leicht breiter (etwa 1,05–1,15:1) und braucht das Hochformat-Layout.
     * Echte Querdisplays liegen bei 16:9 oder breiter. Die Schwelle liegt dazwischen.
     */
    const val LANDSCAPE_MIN_ASPECT = 1.4f

    fun landscapeLayout(widthDp: Float, heightDp: Float): Boolean =
        heightDp > 0f && widthDp >= heightDp * LANDSCAPE_MIN_ASPECT

    /**
     * Sichtbares Menü: im Querformat Shownotes, solange noch nichts gewählt ist.
     * Im Hochformat bleibt der Bereich leer, bis eine Taste getippt wird.
     */
    fun visibleMenu(openMenu: String?, landscape: Boolean): String? =
        openMenu ?: if (landscape) "Shownotes" else null

    /** Querformat wechselt nur zwischen Menüs. Hochformat schließt dieselbe Taste wieder. */
    fun nextMenu(openMenu: String?, tapped: String, landscape: Boolean): String? =
        if (landscape) tapped else if (openMenu == tapped) null else tapped
}
