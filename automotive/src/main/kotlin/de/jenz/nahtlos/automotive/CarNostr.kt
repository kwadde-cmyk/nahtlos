package de.jenz.nahtlos.automotive

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.jenz.nahtlos.core.nostr.NostrViewModel

@Composable
fun CarNostr(nostr: NostrViewModel, configured: Boolean = true) {
    val ui by nostr.state.collectAsStateWithLifecycle()
    var relays by remember(ui.relays) { mutableStateOf(ui.relays) }
    Column(Modifier.fillMaxWidth()) {
        Text("Nostr", style = MaterialTheme.typography.headlineLarge)
        if (!configured) {
            Text("Benötigt einen gekoppelten Server", modifier = Modifier.padding(top = 8.dp))
            return@Column
        }
        Text(
            "Das Auto legt keinen Schlüssel an. Das Handy legt den öffentlichen Schlüssel auf den Server und signiert mit Amber. Kommentare, Likes und Zaps warten höchstens 90 Sekunden aufs Handy.",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        if (ui.loggedIn) {
            Text(ui.name.ifBlank { "Angemeldet" }, style = MaterialTheme.typography.titleLarge)
            Text(ui.pubkey.take(16) + "…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            AutoActionButton(
                label = "Abmelden",
                onClick = nostr::logout,
                modifier = Modifier.fillMaxWidth().height(76.dp).padding(top = 8.dp),
                primary = false,
            )
        }
        AutoActionButton(
            label = if (ui.busy) "Hole …" else "Konto vom Handy holen",
            onClick = nostr::pullFromPhone,
            enabled = !ui.busy,
            modifier = Modifier.fillMaxWidth().height(76.dp),
            primary = true,
        )
        if (ui.notice.isNotBlank()) {
            val notice = if (ui.notice.contains("Server fehlt") || ui.notice.contains("Handy koppeln")) {
                "Benötigt einen gekoppelten Server"
            } else {
                ui.notice
            }
            Text(notice, modifier = Modifier.padding(top = 8.dp))
        }
        Text("Relays", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
        OutlinedTextField(
            value = relays,
            onValueChange = { relays = it },
            label = { Text("Eine Adresse pro Zeile") },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            colors = autoFieldColors(),
        )
        AutoActionButton(
            label = "Relays speichern",
            onClick = { nostr.saveRelays(relays) },
            modifier = Modifier.fillMaxWidth().height(64.dp).padding(top = 8.dp),
            primary = false,
        )
    }
}
