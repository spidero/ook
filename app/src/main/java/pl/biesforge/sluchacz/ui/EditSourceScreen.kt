package pl.biesforge.sluchacz.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.Source
import pl.biesforge.sluchacz.data.SourceType
import pl.biesforge.sluchacz.remote.Remote

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSourceScreen(id: String?, onDone: () -> Unit) {
    val existing = remember(id) { id?.let { App.sources.get(it) } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: SourceType.HTTP) }
    var url by remember { mutableStateOf(existing?.url ?: "") }
    var user by remember { mutableStateOf(existing?.user ?: "") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var passive by remember { mutableStateOf(existing?.ftpPassive ?: true) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun build(): Source {
        val u = Source.normalizeUrl(type, url)
        val base = Source(
            name = name.ifBlank { android.net.Uri.parse(u).host ?: "Źródło" },
            type = type, url = u, user = user.trim(), password = password, ftpPassive = passive,
        )
        return if (existing != null) base.copy(id = existing.id) else base
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existing == null) "Nowe źródło" else "Edytuj źródło") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz") }
                },
                actions = {
                    if (existing != null) {
                        IconButton(onClick = { App.sources.delete(existing.id); onDone() }) {
                            Icon(Icons.Default.Delete, "Usuń")
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceType.entries.forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Nazwa") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                url, { url = it },
                label = { Text("Adres") },
                placeholder = {
                    Text(if (type == SourceType.HTTP) "https://serwer.pl/audiobooki/" else "ftp://192.168.1.10:21/audiobooki")
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                user, { user = it },
                label = { Text("Login (opcjonalnie)") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                password, { password = it },
                label = { Text(if (type == SourceType.HTTP && user.isBlank()) "Hasło / token Bearer" else "Hasło") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            if (type != SourceType.HTTP) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(passive, { passive = it })
                    Text("Tryb pasywny (zalecany)")
                }
            }
            Text(
                when (type) {
                    SourceType.HTTP -> "Katalog musi mieć włączony listing plików (np. nginx: autoindex on). " +
                        "Login+hasło = HTTP Basic; samo hasło bez loginu = token Bearer."
                    SourceType.FTP -> "Zwykły FTP – hasło leci otwartym tekstem, używaj w sieci domowej/VPN."
                    SourceType.FTPS -> "FTP z szyfrowaniem TLS (explicit, AUTH TLS)."
                },
                style = MaterialTheme.typography.bodySmall,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    enabled = !testing && url.isNotBlank(),
                    onClick = {
                        testing = true
                        testResult = "Łączenie…"
                        scope.launch {
                            val s = build()
                            testResult = withContext(Dispatchers.IO) {
                                runCatching { Remote.browser(s).list(s, s.rootPath) }.fold(
                                    { l -> "OK – katalogów: ${l.count { it.isDir }}, plików audio: ${l.count { !it.isDir }}" },
                                    { e -> "Błąd: ${e.message ?: e.javaClass.simpleName}" },
                                )
                            }
                            testing = false
                        }
                    },
                ) { Text("Testuj") }
                Button(
                    enabled = url.isNotBlank(),
                    onClick = { App.sources.upsert(build()); onDone() },
                ) { Text("Zapisz") }
            }
            testResult?.let { Text(it) }
        }
    }
}
