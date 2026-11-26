package id.ac.pens.care.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.ac.pens.care.data.Condition
import id.ac.pens.care.data.Equipment
import id.ac.pens.care.data.Report
import id.ac.pens.care.data.Role

private enum class EquipmentFilter(val label: String, private val condition: Condition? = null) {
    ALL("Semua"),
    UNVERIFIED("Belum Diverifikasi"),
    GOOD(Condition.GOOD),
    DAMAGED(Condition.DAMAGED),
    INSPECTION(Condition.INSPECTION),
    REPAIR(Condition.REPAIR),
    UNAVAILABLE("Tidak Tersedia");

    constructor(condition: Condition) : this(condition.label, condition)

    companion object {
        fun statusOf(item: Equipment): EquipmentFilter =
            if (!item.verified) UNVERIFIED
            else if (item.available) entries.first { it.condition == item.condition } else UNAVAILABLE
    }
}

@Composable
internal fun EquipmentScreen(equipment: List<Equipment>, loadEquipmentPhoto: (Long) -> ByteArray?, onBack: () -> Unit, onItem: (Long) -> Unit) {
    var filter by rememberSaveable { mutableStateOf(EquipmentFilter.ALL) }
    val shown = equipment.filter { filter == EquipmentFilter.ALL || filter == EquipmentFilter.statusOf(it) }
    PageHeader("Kondisi Peralatan", onBack)
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                EquipmentFilter.entries.forEach { option ->
                    FilterChip(selected = option == filter, onClick = { filter = option }, label = { Text(option.label) })
                }
            }
        }
        if (shown.isEmpty()) item {
            EmptyMessage("Peralatan tidak ditemukan", "Pilih filter lain untuk melihat peralatan.", Icons.Rounded.Build)
        }
        items(shown, key = { it.id }) { item ->
            Row(
                Modifier.fillMaxWidth().clip(Shape).background(White).border(1.dp, Line, Shape)
                    .clickable { onItem(item.id) }.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                EquipmentPhoto(item, Modifier.size(62.dp), loadEquipmentPhoto)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Small(item.category)
                    Location(item.location)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (item.verified) {
                        Tag(item.condition.label, item.condition.tone())
                        Tag(if (item.available) "Tersedia" else "Tidak Tersedia", if (item.available) Teal else Muted)
                    } else Tag("Belum Diverifikasi", Muted)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
internal fun EquipmentDetailScreen(
    role: Role, equipment: Equipment, loadEquipmentPhoto: (Long) -> ByteArray?, reports: List<Report>, onBack: () -> Unit,
    loadPhoto: (Long) -> ByteArray?, onReport: (Long) -> Unit
) {
    PageHeader("Detail Peralatan", onBack)
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Panel {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EquipmentPhoto(equipment, Modifier.size(76.dp), loadEquipmentPhoto)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Section(equipment.name)
                        Small(equipment.type.label)
                        Small(equipment.category)
                        Location(equipment.location)
                    }
                }
                if (equipment.verified) {
                    Section("Hasil Peninjauan Terakhir")
                    Tag(equipment.condition.label, equipment.condition.tone())
                    Tag(if (equipment.available) "Tersedia" else "Tidak Tersedia", if (equipment.available) Teal else Muted)
                } else {
                    Tag("Belum Diverifikasi", Muted)
                    Small("Kondisi dan ketersediaan ditetapkan Admin saat laporan diselesaikan.")
                }
            }
        }
        item { Section(if (role == Role.ADMIN) "Riwayat Pemeliharaan" else "Riwayat Laporan Saya") }
        if (reports.isEmpty()) item {
            EmptyMessage("Belum ada riwayat", "Laporan terkait alat ini akan muncul di sini.", Icons.Rounded.Build)
        }
        items(reports, key = { it.id }) { report ->
            ReportRow(report, loadPhoto) { onReport(report.id) }
        }
    }
}
