package id.ac.pens.care.data

internal data class Feedback(val message: String, val sender: String, val at: Long)

internal interface CareSession {
    val role: Role
    val profile: AccountProfile
    fun saveProfile(value: AccountProfile, requestedEmail: String): AccountProfile
    fun refreshEmail(value: AccountProfile): AccountProfile = value

    fun equipmentPhoto(id: Long): ByteArray?
    fun sendFeedback(message: String)
    fun feedback(): List<Feedback>
    fun snapshot(): CareSnapshot
    fun detail(id: Long): ReportDetail
    fun photo(id: Long): ByteArray?
    fun submit(draftKey: String, draft: ReportDraft, photo: ByteArray?): Long
    fun advance(report: Report, next: Status, note: String, finalReview: FinalReview? = null, photo: ByteArray? = null)
    fun signOut() {}
}

internal class DemoCareSession(
    override val role: Role,
    private val store: CareStore
) : CareSession {
    override var profile = store.profile(role)
        private set
    override fun saveProfile(value: AccountProfile, requestedEmail: String): AccountProfile {
        store.saveProfile(role, value.copy(email = requestedEmail))
        return store.profile(role).also { profile = it }
    }

    override fun equipmentPhoto(id: Long) = store.equipmentPhoto(id)
    override fun sendFeedback(message: String) = store.sendFeedback(role, message)
    override fun feedback() = store.feedback(role)
    override fun snapshot() = store.snapshot(role)
    override fun detail(id: Long) = store.detail(role, id)
    override fun photo(id: Long) = store.photo(role, id)
    override fun submit(draftKey: String, draft: ReportDraft, photo: ByteArray?) =
        store.submit(role, draftKey, draft, photo)
    override fun advance(report: Report, next: Status, note: String, finalReview: FinalReview?, photo: ByteArray?) =
        store.advance(role, report.id, next, note, finalReview, report.status, photo)
}
