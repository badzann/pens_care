package id.ac.pens.care.data

enum class Role(val username: String, val displayName: String, val title: String) {
    STAFF("petugas", "Petugas PENS", "Petugas"),
    ADMIN("admin", "Admin Sarana", "Admin");

    companion object {
        const val DEMO_PASSWORD = "Demo123"

        fun authenticate(username: String, password: String): Role? =
            entries.firstOrNull {
                it.username.equals(username.trim(), ignoreCase = true) && password == DEMO_PASSWORD
            }
    }
}

enum class Condition(val label: String) {
    GOOD("Baik"), INSPECTION("Perlu Inspeksi"), DAMAGED("Rusak"), REPAIR("Dalam Perbaikan")
}

enum class EquipmentType(val label: String, val defaultCategory: String) {
    CUTTING("Alat pemotong", "Peralatan Kebun"),
    WATERING("Alat penyiraman", "Peralatan Kebun"),
    SWEEPING("Alat sapu dan pel", "Peralatan Kebersihan"),
    WASTE("Wadah dan alat pengangkut sampah", "Peralatan Kebersihan"),
    POWERED_CLEANING("Alat kebersihan elektrik", "Peralatan Kebersihan"),
    ACCESS("Alat akses dan jangkauan", "Peralatan Umum"),
    PROTECTION("Alat pelindung diri", "Peralatan Keselamatan"),
    OTHER("Lainnya", "Peralatan Umum")
}

enum class Status(val label: String, val guidance: String) {
    SUBMITTED("Laporan Dikirim", "Laporan diterima dan menunggu tinjauan admin."),
    REVIEW("Sedang Ditinjau", "Admin sedang memeriksa laporan kerusakan."),
    APPROVED("Disetujui", "Admin telah menyetujui tindak lanjut."),
    REPAIR("Dalam Perbaikan", "Peralatan sedang ditangani untuk diperbaiki."),
    REPLACEMENT("Penggantian Diminta", "Permintaan penggantian sudah dicatat."),
    COMPLETED("Selesai", "Tindak lanjut telah diselesaikan."),
    REJECTED("Ditolak", "Admin menghentikan tindak lanjut laporan ini.");

    val isClosed: Boolean
        get() = this == COMPLETED || this == REJECTED

    fun next(): List<Status> = when (this) {
        SUBMITTED -> listOf(REVIEW)
        REVIEW -> listOf(APPROVED, REJECTED)
        APPROVED -> listOf(REPAIR, REPLACEMENT)
        REPAIR -> listOf(COMPLETED, REPLACEMENT)
        REPLACEMENT -> listOf(COMPLETED)
        COMPLETED, REJECTED -> emptyList()
    }
}

data class Equipment(
    val id: Long,
    val name: String,
    val type: EquipmentType,
    val category: String,
    val location: String,
    val imageKey: String,
    val condition: Condition,
    val available: Boolean,
    val verified: Boolean = false
)

data class FinalReview(val condition: Condition, val available: Boolean)

data class ReportDraft(
    val equipmentName: String,
    val equipmentType: EquipmentType,
    val category: String,
    val location: String,
    val description: String
)

data class Report(
    val id: Long,
    val code: String,
    val equipmentId: Long,
    val equipmentName: String,
    val equipmentType: EquipmentType,
    val category: String,
    val location: String,
    val description: String,
    val author: String,
    val createdAt: Long,
    val status: Status,
    val hasPhoto: Boolean
)

data class StatusEvent(
    val status: Status,
    val at: Long,
    val actor: String,
    val note: String,
    val finalReview: FinalReview? = null
)

data class ReportDetail(val report: Report, val timeline: List<StatusEvent>, val photo: ByteArray?)

data class CareSnapshot(val equipment: List<Equipment>, val reports: List<Report>)
