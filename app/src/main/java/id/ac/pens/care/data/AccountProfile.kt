package id.ac.pens.care.data

internal enum class Job(val label: String) {
    CLEANER("Petugas Kebersihan"), GARDENER("Tukang Kebun")
}

internal data class AccountProfile(
    val name: String, val email: String = "", val phone: String = "",
    val job: Job? = null, val photo: ByteArray? = null, val pendingEmail: String = ""
)
