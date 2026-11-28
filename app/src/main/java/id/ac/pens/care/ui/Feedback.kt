package id.ac.pens.care.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.ac.pens.care.data.*
import kotlinx.coroutines.*

@Composable
internal fun FeedbackScreen(session: CareSession, onBack: () -> Unit) {
    PageHeader("Kritik dan Saran", onBack)
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    if (session.role == Role.STAFF) {
        var draft by rememberSaveable { mutableStateOf("") }
        var sending by remember { mutableStateOf(false) }
        var sent by remember { mutableStateOf(false) }
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Sampaikan kritik dan saran Anda untuk membantu kami meningkatkan kualitas PENS CARE.",
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedTextField(
                draft, { if (it.length <= 2000) { draft = it; sent = false } },
                Modifier.fillMaxWidth(),
                enabled = !sending, minLines = 4, maxLines = 6,
                placeholder = { Text("Tulis pesan Anda di sini...") }
            )
            Button(enabled = !sending && draft.isNotBlank(), onClick = {
                if (!sending && draft.isNotBlank()) {
                    sending = true
                    val message = draft.trim()
                    error = ""
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { session.sendFeedback(message) }
                            draft = ""
                            sent = true
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = "Pesan gagal dikirim. Silakan coba lagi." }
                        finally { sending = false }
                    }
                }
            }) { Text(if (sending) "Mengirim…" else "Kirim") }
            if (sent) Small("Pesan terkirim.")
            if (error.isNotEmpty()) Small(error)
        }
    } else {
        var messages by remember { mutableStateOf<List<Feedback>?>(null) }
        var retry by remember { mutableIntStateOf(0) }
        LaunchedEffect(session, retry) {
            error = ""
            try { messages = withContext(Dispatchers.IO) { session.feedback() } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Kotak masuk gagal dimuat." }
        }
        LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                error.isNotEmpty() -> item { Text(error); TextButton({ retry++ }) { Text("Coba lagi") } }
                messages == null -> item { CircularProgressIndicator() }
                messages!!.isEmpty() -> item { Text("Belum ada pesan.") }
                else -> items(messages.orEmpty()) { entry ->
                    Panel { Section(entry.sender); Small(formattedDate(entry.at)); Text(entry.message) }
                }
            }
        }
    }
}
