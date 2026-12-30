package de.jenz.nahtlos.automotive

/**
 * Einstellungen, Koppel-Ansicht und Fahrsperre.
 * [back] liefert null, wenn die Activity zum Mediencenter verlassen werden soll.
 * Während der Fahrt gibt es keine andere Ansicht und keinen Sprung in die Kopplung.
 */
data class AutoNav(
    val parked: AutoScreen = AutoScreen.Settings,
    val driving: Boolean = false,
) {
    val visible: AutoScreen
        get() = if (driving) AutoScreen.Locked else parked

    fun openPairing(): AutoNav = if (driving) this else copy(parked = AutoScreen.Pairing)

    fun openWallet(): AutoNav = if (driving) this else copy(parked = AutoScreen.Wallet)

    fun openNostr(): AutoNav = if (driving) this else copy(parked = AutoScreen.Nostr)

    fun openTransfer(): AutoNav = if (driving) this else copy(parked = AutoScreen.Transfer)

    fun withDriving(nowDriving: Boolean): AutoNav = copy(driving = nowDriving)

    fun back(): AutoNav? = when {
        driving -> null
        parked == AutoScreen.Pairing || parked == AutoScreen.Wallet || parked == AutoScreen.Nostr || parked == AutoScreen.Transfer -> copy(parked = AutoScreen.Settings)
        else -> null
    }

    companion object {
        fun initial(openPairing: Boolean): AutoNav =
            AutoNav(parked = if (openPairing) AutoScreen.Pairing else AutoScreen.Settings)
    }
}

enum class AutoScreen { Settings, Pairing, Wallet, Nostr, Transfer, Locked }
