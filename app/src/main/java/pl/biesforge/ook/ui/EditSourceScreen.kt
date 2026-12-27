package pl.biesforge.ook.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.biesforge.ook.App
import pl.biesforge.ook.R
import pl.biesforge.ook.data.Source
import pl.biesforge.ook.data.SourceType
import pl.biesforge.ook.remote.LocalBrowser
import pl.biesforge.ook.remote.Remote

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var localFolderName by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.onSuccess {
                url = treeUri.toString()
                testResult = null
            }.onFailure { error ->
                url = ""
                localFolderName = ""
                testResult = error.message ?: error.javaClass.simpleName
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(type, url) {
        if (type == SourceType.LOCAL && url.startsWith("content://")) {
            localFolderName = withContext(Dispatchers.IO) {
                runCatching { LocalBrowser.rootName(ctx, Uri.parse(url)) }.getOrNull().orEmpty()
            }
        }
    }

    fun build(): Source {
        val u = Source.normalizeUrl(type, url)
        val base = Source(
            name = name.ifBlank {
                if (type == SourceType.LOCAL) localFolderName.ifBlank { ctx.getString(R.string.source_default_name) }
                else Uri.parse(u).host ?: ctx.getString(R.string.source_default_name)
            },
            type = type, url = u, user = user.trim(), password = password, ftpPassive = passive,
        )
        return if (existing != null) base.copy(id = existing.id) else base
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (existing == null) R.string.source_new else R.string.source_edit)) },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
                actions = {
                    if (existing != null) {
                        IconButton(onClick = {
                            App.progress.deleteForSource(existing.id)
                            App.sources.delete(existing.id)
                            onDone()
                        }) {
                            Icon(Icons.Default.Delete, stringResource(R.string.action_delete))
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceType.entries.forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick = {
                            if (type != t && t == SourceType.LOCAL) {
                                user = ""
                                password = ""
                            }
                            if (type == SourceType.LOCAL && t != SourceType.LOCAL) {
                                url = ""
                                localFolderName = ""
                            } else if (t == SourceType.LOCAL && !url.startsWith("content://")) {
                                url = ""
                            }
                            type = t
                            testResult = null
                        },
                        label = {
                            Text(if (t == SourceType.LOCAL) stringResource(R.string.source_type_local) else t.label)
                        },
                    )
                }
            }
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.source_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (type == SourceType.LOCAL) {
                OutlinedButton(onClick = { folderPicker.launch(url.takeIf { it.startsWith("content://") }?.let(Uri::parse)) }) {
                    Text(stringResource(R.string.source_select_local_folder))
                }
                if (url.isNotBlank()) {
                    Text(stringResource(R.string.source_local_folder_selected, localFolderName.ifBlank { url }))
                }
            } else {
                OutlinedTextField(
                    url, { url = it },
                    label = { Text(stringResource(R.string.source_url)) },
                    placeholder = {
                        Text(stringResource(when (type) {
                            SourceType.HTTP -> R.string.source_url_hint_http
                            SourceType.WEBDAV -> R.string.source_url_hint_webdav
                            SourceType.FTP, SourceType.FTPS -> R.string.source_url_hint_ftp
                            SourceType.LOCAL -> error("Local folder does not use a URL field")
                        }))
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    user, { user = it },
                    label = { Text(stringResource(R.string.source_user)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    password, { password = it },
                    label = {
                        Text(stringResource(if ((type == SourceType.HTTP || type == SourceType.WEBDAV) && user.isBlank()) R.string.source_password_or_token else R.string.source_password))
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (type == SourceType.FTP || type == SourceType.FTPS) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(passive, { passive = it })
                    Text(stringResource(R.string.source_ftp_passive))
                }
            }
            Text(
                stringResource(
                    when (type) {
                        SourceType.HTTP -> R.string.source_hint_http
                        SourceType.WEBDAV -> R.string.source_hint_webdav
                        SourceType.FTP -> R.string.source_hint_ftp
                        SourceType.FTPS -> R.string.source_hint_ftps
                        SourceType.LOCAL -> R.string.source_hint_local
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    enabled = !testing && if (type == SourceType.LOCAL) url.startsWith("content://") else url.isNotBlank(),
                    onClick = {
                        testing = true
                        testResult = ctx.getString(R.string.source_connecting)
                        scope.launch {
                            val s = build()
                            testResult = withContext(Dispatchers.IO) {
                                runCatching { Remote.browser(s).list(s, s.rootPath) }.fold(
                                    { l -> ctx.getString(R.string.source_test_ok, l.count { it.isDir }, l.count { !it.isDir }) },
                                    { e -> ctx.getString(R.string.error_with_message, e.message ?: e.javaClass.simpleName) },
                                )
                            }
                            testing = false
                        }
                    },
                ) { Text(stringResource(R.string.source_test)) }
                Button(
                    enabled = if (type == SourceType.LOCAL) url.startsWith("content://") else url.isNotBlank(),
                    onClick = { App.sources.upsert(build()); onDone() },
                ) { Text(stringResource(R.string.action_save)) }
            }
            testResult?.let { Text(it) }
        }
    }
}
