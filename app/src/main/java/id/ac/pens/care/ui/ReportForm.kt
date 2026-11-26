package id.ac.pens.care.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import id.ac.pens.care.data.EquipmentType
import id.ac.pens.care.data.Photos
import id.ac.pens.care.data.ReportDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
internal fun ReportForm(
    busy: Boolean,
    onBack: () -> Unit,
    onSubmit: (String, ReportDraft, File?) -> Unit
) {
    val draftKey = rememberSaveable { UUID.randomUUID().toString() }
    var equipmentName by rememberSaveable { mutableStateOf("") }
    var equipmentType by rememberSaveable { mutableStateOf<EquipmentType?>(null) }
    var manualCategory by rememberSaveable { mutableStateOf(false) }
    var customCategory by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var photoName by rememberSaveable { mutableStateOf<String?>(null) }
    var loadingPhoto by remember { mutableStateOf(false) }
    var missingPhoto by remember { mutableStateOf(false) }
    var validationShown by rememberSaveable { mutableStateOf(false) }
    val category = if (manualCategory) customCategory else equipmentType?.defaultCategory.orEmpty()
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val enabled = !busy && !loadingPhoto
    val photo = photoName?.let { Photos.draftFile(context, it) }

    PageHeader("Laporan Kerusakan", { if (!busy) onBack() })
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Nama Alat *")
            OutlinedTextField(
                value = equipmentName, onValueChange = { if (it.length <= 80) equipmentName = it },
                enabled = enabled, singleLine = true, shape = FieldShape,
                isError = validationShown && equipmentName.isBlank(),
                placeholder = { Text("Contoh: Gunting Pangkas") },
                supportingText = if (validationShown && equipmentName.isBlank()) ({ Text("Isi nama alat.") }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Jenis Peralatan *")
            ChoiceField(
                equipmentType?.label ?: "Pilih jenis peralatan", EquipmentType.entries, { it.label }, enabled,
                error = validationShown && equipmentType == null
            ) { equipmentType = it }
            if (validationShown && equipmentType == null) Small("Pilih jenis peralatan.", Red)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Kategori *")
            OutlinedTextField(
                value = category, onValueChange = { if (it.length <= 80) customCategory = it },
                readOnly = !manualCategory, enabled = enabled, singleLine = true,
                isError = validationShown && manualCategory && category.isBlank(),
                placeholder = { Text(if (manualCategory) "Ketik kategori" else "Terisi setelah jenis dipilih") },
                supportingText = if (validationShown && manualCategory && category.isBlank()) {
                    { Text("Isi kategori peralatan.") }
                } else null,
                modifier = Modifier.fillMaxWidth(), shape = FieldShape
            )
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(manualCategory, enabled, Role.Checkbox) { manualCategory = it }
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = manualCategory, onCheckedChange = null, enabled = enabled)
                Text("Isi kategori manual", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Lokasi *")
            OutlinedTextField(
                value = location, onValueChange = { if (it.length <= 90) location = it },
                enabled = enabled, singleLine = true, shape = FieldShape,
                isError = validationShown && location.isBlank(),
                placeholder = { Text("Contoh: Taman Gedung D4") },
                supportingText = if (validationShown && location.isBlank()) ({ Text("Isi lokasi alat.") }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Deskripsi *")
            OutlinedTextField(
                value = description, onValueChange = { if (it.length <= 500) description = it },
                enabled = enabled, minLines = 3, maxLines = 6, shape = FieldShape,
                placeholder = { Text("Jelaskan kerusakan yang ditemukan") },
                isError = validationShown && description.isBlank(),
                supportingText = {
                    Row(Modifier.fillMaxWidth()) {
                        if (validationShown && description.isBlank()) Text("Isi deskripsi kerusakan.")
                        Spacer(Modifier.weight(1f))
                        Text("${description.length}/500")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        PhotoPicker("Foto Kerusakan (opsional)", photoName, enabled, loadingPhoto, { loadingPhoto = it }, { photoName = it; missingPhoto = false })
        if (missingPhoto) Small("Foto sudah tidak tersedia. Hapus atau pilih ulang foto.", Red)
        Button(
            onClick = {
                validationShown = true
                val type = equipmentType
                if (type != null && equipmentName.isNotBlank() && category.isNotBlank() &&
                    location.isNotBlank() && description.isNotBlank()
                ) {
                    if (photo != null && !photo.isFile) {
                        missingPhoto = true
                    } else {
                        onSubmit(draftKey, ReportDraft(equipmentName, type, category, location, description), photo)
                    }
                }
            },
            enabled = enabled, shape = FieldShape, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
        ) {
            Icon(Icons.AutoMirrored.Rounded.Send, null)
            Spacer(Modifier.width(8.dp))
            Text(if (busy) "Menyimpan laporan…" else "Kirim Laporan", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
internal fun PhotoPicker(label: String, photoName: String?, enabled: Boolean, loadingPhoto: Boolean,
    onLoading: (Boolean) -> Unit, onPhoto: (String?) -> Unit) {
    var cameraName by rememberSaveable { mutableStateOf<String?>(null) }
    var photoError by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val photo = photoName?.let { Photos.draftFile(context, it) }
    fun importPhoto(uri: Uri, capture: File? = null) {
        onLoading(true)
        photoError = null
        scope.launch {
            try {
                val imported = withContext(Dispatchers.IO) { Photos.import(context, uri) }
                photo?.delete()
                onPhoto(imported)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                photoError = "Foto gagal dibuka. Pilih gambar lain atau ambil ulang."
            } finally {
                capture?.delete()
                onLoading(false)
            }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = cameraName?.let { Photos.capturedFile(context, it) }
        cameraName = null
        if (file != null) {
            if (taken) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                importPhoto(uri, file)
            } else {
                file.delete()
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importPhoto(uri)
    }
    val preview by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, photoName) {
        value = null
        if (photo != null) value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(photo.absolutePath)?.asImageBitmap()
        }
    }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(label)
            if (photoName != null) {
                val image = preview
                Box(Modifier.fillMaxWidth()) {
                    if (image != null) {
                        Image(
                            image, "Pratinjau foto kerusakan",
                            Modifier.fillMaxWidth().height(150.dp).clip(FieldShape), contentScale = ContentScale.Crop
                        )
                    } else {
                        Small("Pratinjau foto belum tersedia.", modifier = Modifier.padding(12.dp))
                    }
                    FilledIconButton(
                        onClick = { photo?.delete(); onPhoto(null); photoError = null },
                        enabled = enabled,
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = White, contentColor = Navy)
                    ) { Icon(Icons.Rounded.Close, "Hapus foto") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        photoError = null
                        try {
                            val file = Photos.newCapture(context)
                            cameraName = file.name
                            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
                        } catch (e: Exception) {
                            cameraName?.let { Photos.capturedFile(context, it).delete() }
                            cameraName = null
                            photoError = "Kamera tidak tersedia. Anda bisa memilih foto dari galeri."
                        }
                    },
                    enabled = enabled, modifier = Modifier.weight(1f), shape = FieldShape,
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 8.dp)
                ) {
                    Icon(painterResource(android.R.drawable.ic_menu_camera), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Kamera")
                }
                OutlinedButton(
                    onClick = {
                        try {
                            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        } catch (e: Exception) {
                            photoError = "Pemilih foto tidak tersedia di perangkat ini."
                        }
                    },
                    enabled = enabled, modifier = Modifier.weight(1f), shape = FieldShape,
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 8.dp)
                ) {
                    Icon(painterResource(android.R.drawable.ic_menu_gallery), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Galeri")
                }
            }
            if (loadingPhoto) LinearProgressIndicator(Modifier.fillMaxWidth())
            photoError?.let { Small(it, Red) }
        }
}

@Composable
internal fun FieldLabel(text: String) {
    Text(text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> ChoiceField(
    label: String, choices: List<T>, format: (T) -> String, enabled: Boolean = true, error: Boolean = false,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded && enabled, onExpandedChange = { expanded = it && enabled }) {
        OutlinedTextField(
            value = label, onValueChange = {}, readOnly = true, singleLine = true, enabled = enabled,
            isError = error, shape = FieldShape,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
        )
        ExposedDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            choices.forEach {
                DropdownMenuItem(
                    text = { Text(format(it)) },
                    onClick = { onSelect(it); expanded = false }
                )
            }
        }
    }
}
