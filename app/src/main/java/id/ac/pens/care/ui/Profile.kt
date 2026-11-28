package id.ac.pens.care.ui

import android.util.Patterns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.ac.pens.care.data.AccountProfile
import id.ac.pens.care.data.Job
import id.ac.pens.care.data.Photos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProfileAvatar(photo: ByteArray?, size: Dp) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, photo) {
        value = photo?.let { withContext(Dispatchers.Default) { Photos.thumbnail(it)?.asImageBitmap() } }
    }
    Box(Modifier.size(size).clip(CircleShape).background(Ice), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image == null) Icon(Icons.Rounded.Person, null, Modifier.fillMaxSize(.7f), tint = Blue)
        else Image(image, "Foto profil", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun ProfileEditor(
    profile: AccountProfile, staff: Boolean, cloud: Boolean, busy: Boolean, onBack: () -> Unit,
    refresh: suspend () -> AccountProfile, save: (AccountProfile, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(profile.name) }
    var phone by rememberSaveable { mutableStateOf(profile.phone) }
    var email by rememberSaveable { mutableStateOf(profile.pendingEmail.ifBlank { profile.email }) }
    var job by rememberSaveable { mutableStateOf(profile.job) }
    var photo by remember { mutableStateOf(profile.photo) }
    var photoFile by rememberSaveable { mutableStateOf<String?>(null) }
    var removed by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var checkingEmail by remember { mutableStateOf(cloud) }
    var checkEmail by remember { mutableIntStateOf(0) }

    LaunchedEffect(checkEmail) {
        if (cloud) {
            checkingEmail = true
            val previous = profile.pendingEmail.ifBlank { profile.email }
            try {
                val current = refresh()
                if (email == previous) email = current.pendingEmail.ifBlank { current.email }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Status email belum dapat diperiksa." }
            finally { checkingEmail = false }
        }
    }
    LaunchedEffect(photoFile) {
        val file = photoFile ?: return@LaunchedEffect
        working = true
        try {
            photo = withContext(Dispatchers.IO) { Photos.draftFile(context, file).readBytes() }
        } catch (_: java.io.IOException) {
            photoFile = null
            error = "Pilih kembali foto profil."
        } finally { working = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            working = true
            try {
                val file = withContext(Dispatchers.IO) { Photos.import(context, uri) }
                photoFile = file
                removed = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                working = false
                error = "Foto tidak bisa dibuka. Pilih gambar lain."
            }
        }
    }
    val enabled = !busy && !working && !checkingEmail
    val validEmail = (!cloud && email.isBlank()) || Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    PageHeader("Edit Profil", { if (!busy) onBack() })
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ProfileAvatar(if (removed) null else photo, 79.dp)
                TextButton({ picker.launch("image/*") }, enabled = enabled) {
                    Text(if (removed || photo == null) "Pilih foto" else "Ganti foto")
                }
                if (!removed && photo != null) TextButton({ photoFile = null; removed = true }, enabled = enabled) { Text("Hapus foto") }
            }
            OutlinedTextField(name, { if (it.length <= 80) name = it }, Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text("Nama") }, singleLine = true)
            OutlinedTextField(phone, { if (it.length <= 32) phone = it }, Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text("Nomor HP") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text("Email login") }, singleLine = true, isError = !validEmail,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            if (profile.pendingEmail.isNotBlank()) {
                Small("Email aktif: ${profile.email}. Menunggu verifikasi: ${profile.pendingEmail}.")
                TextButton({ checkEmail++ }, enabled = enabled) { Text("Periksa verifikasi") }
            }
            if (staff) {
                FieldLabel("Jenis pekerjaan")
                ChoiceField(job?.label ?: "Pilih jenis pekerjaan", Job.entries, { it.label }, enabled) { job = it }
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                save(
                    profile.copy(
                        name = name.trim(),
                        phone = phone.trim(),
                        job = if (staff) job else profile.job,
                        photo = if (removed) null else photo
                    ),
                    email.trim()
                )
            }, enabled = enabled && name.isNotBlank() && validEmail, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Menyimpan…" else "Simpan profil")
            }
        }
    }
}
