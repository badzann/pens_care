package id.ac.pens.care.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role as AccessibilityRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.ac.pens.care.data.FinalReview
import id.ac.pens.care.data.Condition
import id.ac.pens.care.data.CareSnapshot
import id.ac.pens.care.data.Equipment
import id.ac.pens.care.data.Report
import id.ac.pens.care.data.ReportDetail
import id.ac.pens.care.data.Role
import id.ac.pens.care.data.Status
import id.ac.pens.care.data.StatusEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ReportFilter(val label: String) {
    ALL("Semua"), ACTIVE("Aktif"), REVIEW("Perlu Ditinjau"), COMPLETED("Selesai"), REJECTED("Ditolak");

    fun matches(report: Report): Boolean = when (this) {
        ALL -> true
        ACTIVE -> !report.status.isClosed
        REVIEW -> report.status == Status.SUBMITTED || report.status == Status.REVIEW
        COMPLETED -> report.status == Status.COMPLETED
        REJECTED -> report.status == Status.REJECTED
    }
}

@Composable
internal fun ReportsScreen(
    role: Role, snapshot: CareSnapshot, loadPhoto: (Long) -> ByteArray?, filter: ReportFilter, onFilter: (ReportFilter) -> Unit,
    onBack: () -> Unit, onReport: (Long) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val search = query.trim()
    val reports = snapshot.reports.filter {
        filter.matches(it) && (it.code.contains(search, true) || it.equipmentName.contains(search, true))
    }
    PageHeader(if (role == Role.ADMIN) "Daftar Laporan" else "Lacak Permintaan", onBack)

    LazyColumn(
        Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Cari ID laporan atau nama alat") }, shape = FieldShape,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (query.isNotEmpty()) ({
                    IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Hapus pencarian") }
                }) else null,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ReportFilter.entries.forEach { option ->
                    FilterChip(selected = filter == option, onClick = { onFilter(option) }, label = { Text(option.label) })
                }
            }
        }
        if (reports.isEmpty()) item {
            EmptyMessage("Laporan tidak ditemukan", "Coba kata kunci atau filter lain.", Icons.AutoMirrored.Rounded.List)
        }
        items(reports, key = { it.id }) { report ->
            ReportRow(report, loadPhoto) { onReport(report.id) }
        }
    }
}

@Composable
internal fun ReportScreen(
    role: Role, detail: ReportDetail, equipment: Equipment?, busy: Boolean, onBack: () -> Unit,
    onUpdate: (Status, String, FinalReview?, java.io.File?) -> Unit
) {
    val report = detail.report
    var editingStatus by rememberSaveable(report.id, report.status) { mutableStateOf(false) }
    val next = report.status.next()
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, detail.photo) {
        value = detail.photo?.let { bytes ->
            withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        }
    }

    PageHeader(if (role == Role.ADMIN) "Detail Laporan" else "Lacak Permintaan", { if (!busy) onBack() })
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Panel(background = Ice) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                EquipmentPhoto(equipment, Modifier.size(54.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Small("ID Laporan")
                    Text(report.code, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text(report.equipmentName, fontWeight = FontWeight.SemiBold)
                }
            }
            Tag(report.status.label, report.status.tone())
        }
        Panel {
            Section("Riwayat Status")
            Column {
                detail.timeline.forEachIndexed { index, event ->
                    TimelineEvent(event, index == detail.timeline.lastIndex)
                }
            }
        }
        if (role == Role.ADMIN && next.isNotEmpty()) {
            if (editingStatus) {
                StatusEditor(report.status, busy, { editingStatus = false }) { selected, note, finalReview, photo ->
                    onUpdate(selected, note, finalReview, photo)
                }
            } else {
                Button(
                    onClick = { editingStatus = true }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = FieldShape
                ) {
                    Icon(Icons.Rounded.Edit, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (busy) "Menyimpan…" else "Perbarui Status", fontWeight = FontWeight.Bold)
                }
            }
        }
        Panel {
            Section("Detail Kerusakan")
            Small(report.equipmentType.label)
            Small("${report.category} • ${formattedDate(report.createdAt)}")
            Location(report.location)
            Text(report.description, style = MaterialTheme.typography.bodyMedium)
            val photo = image
            if (photo != null) {
                Image(
                    photo, "Foto bukti kerusakan", Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(FieldShape),
                    contentScale = ContentScale.Fit
                )
            } else if (report.hasPhoto && detail.photo == null) {
                Small("Foto belum dapat dimuat. Coba muat ulang.")
            } else if (!report.hasPhoto) {
                Small("Tanpa foto lampiran")
            }
        }
        Spacer(Modifier.height(6.dp))
    }

}

@Composable
private fun TimelineEvent(event: StatusEvent, last: Boolean) {
    val tone = if (last) event.status.tone() else Green
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.width(27.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(26.dp).background(tone, CircleShape), contentAlignment = Alignment.Center) {
                when {
                    event.status == Status.REJECTED -> Icon(Icons.Rounded.Close, null, Modifier.size(15.dp), tint = White)
                    !last || event.status == Status.COMPLETED ->
                        Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = White)
                    else -> Box(Modifier.size(7.dp).background(White, CircleShape))
                }
            }
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(ColorForTimeline))
        }
        Column(
            Modifier.weight(1f).padding(bottom = if (last) 0.dp else 13.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(event.status.label, fontWeight = FontWeight.Bold, color = tone)
            Small("${formattedDate(event.at)} • ${event.actor}")
            Small(event.note.ifBlank { event.status.guidance })
            event.finalReview?.let {
                Small("Kondisi akhir: ${it.condition.label}")
                Small(if (it.available) "Tersedia" else "Tidak Tersedia")
            }
        }
    }
}

private val ColorForTimeline = Green.copy(alpha = .38f)

@Composable
private fun StatusEditor(current: Status, busy: Boolean, onDismiss: () -> Unit, onConfirm: (Status, String, FinalReview?, java.io.File?) -> Unit) {
    val options = current.next()
    var selected by rememberSaveable(current) { mutableStateOf(options.singleOrNull()) }
    var note by rememberSaveable(current) { mutableStateOf("") }
    var finalCondition by rememberSaveable(current) { mutableStateOf<Condition?>(null) }
    var finalAvailable by rememberSaveable(current) { mutableStateOf<Boolean?>(null) }
    var photoName by rememberSaveable(current) { mutableStateOf<String?>(null) }
    var loadingPhoto by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val target = selected

    Panel {
        Section("Perbarui Status")
        Small("Status saat ini: ${current.label}")
        Column(Modifier.selectableGroup()) {
            options.forEach { option ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 46.dp)
                        .selectable(selected == option, enabled = !busy, role = AccessibilityRole.RadioButton) { selected = option }
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = selected == option, onClick = null)
                    Text(option.label)
                }
            }
        }
        PhotoPicker("Foto alat terbaru (opsional)", photoName, !busy && !loadingPhoto, loadingPhoto,
            { loadingPhoto = it }, { photoName = it })
        if (target == Status.COMPLETED) {
            FieldLabel("Kondisi Akhir Alat *")
            Column(Modifier.selectableGroup()) {
                Condition.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(finalCondition == option, enabled = !busy, role = AccessibilityRole.RadioButton) { finalCondition = option },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(finalCondition == option, onClick = null, enabled = !busy)
                        Spacer(Modifier.width(8.dp))
                        Text(option.label)
                    }
                }
            }
            FieldLabel("Ketersediaan *")
            Column(Modifier.selectableGroup()) {
                listOf(true, false).forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(finalAvailable == option, enabled = !busy, role = AccessibilityRole.RadioButton) { finalAvailable = option },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(finalAvailable == option, onClick = null, enabled = !busy)
                        Spacer(Modifier.width(8.dp))
                        Text(if (option) "Tersedia" else "Tidak Tersedia")
                    }
                }
            }
        }
        OutlinedTextField(
            enabled = !busy,
            value = note, onValueChange = { if (it.length <= 300) note = it },
            label = { Text(if (target == Status.REJECTED) "Alasan penolakan *" else "Catatan (opsional)") },
            minLines = 2, maxLines = 4, shape = FieldShape, modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Batal") }
            Button(
                enabled = !busy && !loadingPhoto && target != null && (target != Status.REJECTED || note.isNotBlank()) &&
                    (target != Status.COMPLETED || (finalCondition != null && finalAvailable != null)),
                shape = FieldShape,
                onClick = {
                    if (target != null) onConfirm(target, note,
                        if (target == Status.COMPLETED) FinalReview(checkNotNull(finalCondition), checkNotNull(finalAvailable)) else null,
                        photoName?.let { id.ac.pens.care.data.Photos.draftFile(context, it) })
                }
            ) { Text("Simpan Status") }
        }
    }
}
