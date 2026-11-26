package id.ac.pens.care.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant
import java.util.Base64

internal class CareAccessException(val userMessage: String) : IOException(userMessage)
internal class SupabaseResponseException(val status: Int) : IOException("Supabase HTTP $status")

internal class SupabaseCare(private val url: String, private val publishableKey: String) {
    fun signIn(email: String, password: String): CareSession {
        val response = try {
            tokenRequest("password", fields("email" to email.trim(), "password" to password))
        } catch (error: SupabaseResponseException) {
            if (error.status == 400 || error.status == 401) {
                throw CareAccessException("Periksa email, kata sandi, dan konfirmasi akun.")
            }
            throw error
        }
        val user = response.getJSONObject("user")
        val profile = JSONArray(request(
            "/rest/v1/pens_profiles?select=*&user_id=eq.${user.getString("id")}",
            accessToken = response.getString("access_token")
        )).optJSONObject(0) ?: throw CareAccessException("Akun belum memiliki akses PENS CARE.")
        return CloudSession(
            Role.valueOf(profile.getString("role")), AccountProfile(
                name = profile.getString("display_name"), email = user.getString("email"),
                phone = profile.optString("phone", ""),
                job = if (profile.isNull("job")) null else Job.valueOf(profile.getString("job")),
                photo = if (profile.isNull("avatar")) null else Base64.getDecoder().decode(profile.getString("avatar")),
                pendingEmail = user.optString("new_email").takeUnless { it == "null" }.orEmpty()
            ), user.getString("id"), response.tokens()
        )
    }

    private data class Tokens(val access: String, val refresh: String, val expiresAt: Long)

    private inner class CloudSession(
        override val role: Role,
        override var profile: AccountProfile,
        private val userId: String,
        private var tokens: Tokens?
    ) : CareSession {
        @Synchronized
        private fun accessToken(rejected: String? = null): String {
            val current = tokens ?: throw CareAccessException("Sesi berakhir. Silakan masuk kembali.")
            if (current.access != rejected && System.currentTimeMillis() + 30_000 < current.expiresAt) {
                return current.access
            }
            try {
                val renewed = tokenRequest("refresh_token", fields("refresh_token" to current.refresh)).tokens()
                tokens = renewed
                return renewed.access
            } catch (error: SupabaseResponseException) {
                if (error.status in listOf(400, 401, 403)) {
                    tokens = null
                    throw CareAccessException("Sesi berakhir. Silakan masuk kembali.")
                }
                throw error
            }
        }

        @Synchronized
        override fun signOut() {
            val previous = tokens
            tokens = null
            if (previous != null) {
                runCatching { request("/auth/v1/logout?scope=local", "POST", accessToken = previous.access) }
            }
        }

        private fun data(path: String, body: JSONObject? = null): String {
            val access = accessToken()
            val method = if (body == null) "GET" else "POST"
            return try {
                request("/rest/v1/$path", method, body, access)
            } catch (error: SupabaseResponseException) {
                if (error.status != 401) throw error
                request("/rest/v1/$path", method, body, accessToken(rejected = access))
            }
        }

        private fun rows(table: String, filters: String, descending: Boolean = false): List<JSONObject> = buildList {
            var cursor: Long? = null
            val direction = if (descending) "desc" else "asc"
            val comparison = if (descending) "lt" else "gt"
            while (true) {
                val bound = cursor?.let { "&id=$comparison.$it" }.orEmpty()
                val page = JSONArray(data("$table?$filters&order=id.$direction&limit=100$bound"))
                if (page.length() == 0) break
                for (i in 0 until page.length()) add(page.getJSONObject(i))
                cursor = page.getJSONObject(page.length() - 1).getLong("id")
            }
        }

        override fun refreshEmail(value: AccountProfile): AccountProfile {
            val user = JSONObject(request("/auth/v1/user", accessToken = accessToken()))
            return value.copy(email = user.getString("email"),
                pendingEmail = user.optString("new_email").takeUnless { it == "null" }.orEmpty()).also { profile = it }
        }

        override fun saveProfile(value: AccountProfile, requestedEmail: String): AccountProfile {
            try {
                data("rpc/pens_save_profile", fields("p_name" to value.name, "p_phone" to value.phone,
                "p_job" to value.job?.name, "p_avatar" to value.photo?.let { Base64.getEncoder().encodeToString(it) }))
            } catch (e: SupabaseResponseException) {
                throw CareAccessException(when (e.status) {
                    404 -> "Fungsi simpan profil belum tersedia. Periksa migrasi profil Supabase."
                    403 -> "Akun tidak diizinkan menyimpan profil ini."
                    else -> "Profil gagal disimpan (HTTP ${e.status})."
                })
            }
            val saved = JSONArray(data("pens_profiles?select=display_name,phone,job,avatar&user_id=eq.$userId")).optJSONObject(0)
                ?: throw CareAccessException("Profil tersimpan tetapi belum dapat dibaca kembali.")
            val persisted = value.copy(name = saved.getString("display_name"), phone = saved.getString("phone"),
                job = if (saved.isNull("job")) null else Job.valueOf(saved.getString("job")),
                photo = if (saved.isNull("avatar")) null else Base64.getDecoder().decode(saved.getString("avatar")))
            profile = persisted
            if (requestedEmail.equals(value.email, true) || requestedEmail.equals(value.pendingEmail, true)) return persisted
            val user = try {
                JSONObject(request("/auth/v1/user", "PUT", fields("email" to requestedEmail), accessToken()))
            } catch (e: IOException) {
                throw CareAccessException("Profil tersimpan. Permintaan perubahan email belum dapat dikonfirmasi. Buka kembali Edit Profil untuk memeriksa.")
            }
            val confirmed = user.getString("email")
            return persisted.copy(email = confirmed, pendingEmail = if (confirmed.equals(requestedEmail, true)) "" else requestedEmail)
                .also { profile = it }
        }

        override fun equipmentPhoto(id: Long): ByteArray? =
            (data("rpc/pens_equipment_photo", fields("p_id" to id)).takeIf { it.isNotBlank() }?.let { JSONTokener(it).nextValue() } as? String)
                ?.let { Base64.getMimeDecoder().decode(it) }

        override fun sendFeedback(message: String) {
            data("rpc/pens_send_feedback", fields("p_message" to message.trim()))
        }

        override fun feedback() = rows("pens_feedback", "select=id,message,sender,at", descending = true)
            .map { Feedback(it.getString("message"), it.getString("sender"), it.epochMillis("at")) }
            .sortedByDescending { it.at }

        override fun snapshot(): CareSnapshot {
            val items = rows("pens_equipment", "select=*").map { it.equipment() }
            val reports = rows("pens_reports", "select=$reportColumns", descending = true).map { it.report() }
            return CareSnapshot(items, reports)
        }

        override fun detail(id: Long): ReportDetail {
            val record = JSONArray(data("pens_reports?select=$reportColumns&id=eq.$id"))
                .optJSONObject(0)?.report() ?: throw CareAccessException("Laporan tidak ditemukan.")
            val events = JSONArray(data("pens_status_events?select=status,at,actor,note,final_condition,final_available&report_id=eq.$id&order=id.asc"))
            val timeline = buildList {
                for (i in 0 until events.length()) {
                    val row = events.getJSONObject(i)
                    val status = Status.valueOf(row.getString("status"))
                    add(StatusEvent(status, row.epochMillis("at"), row.getString("actor"), row.getString("note"),
                        if (row.isNull("final_condition")) null else FinalReview(
                            Condition.valueOf(row.getString("final_condition")), row.getBoolean("final_available"))))
                    // The events query can see a commit that happened after the report query.
                    if (status == record.status) break
                }
            }
            val image = if (record.hasPhoto) {
                try {
                    photo(id)
                } catch (_: IOException) {
                    null
                }
            } else null
            return ReportDetail(record, timeline, image)
        }

        override fun photo(id: Long): ByteArray? {
            val value = JSONTokener(data("rpc/pens_read_photo", fields("p_id" to id))).nextValue()
            return (value as? String)?.let {
                try {
                    Base64.getMimeDecoder().decode(it)
                } catch (error: IllegalArgumentException) {
                    throw IOException("Foto tidak dapat dibaca.", error)
                }
            }
        }

        override fun submit(draftKey: String, draft: ReportDraft, photo: ByteArray?): Long {
            require(photo == null || photo.size in 1..CareStore.MAX_PHOTO_BYTES)
            return data("rpc/pens_submit_report", fields(
                "p_draft_key" to draftKey,
                "p_name" to draft.equipmentName,
                "p_type" to draft.equipmentType.name,
                "p_category" to draft.category,
                "p_location" to draft.location,
                "p_description" to draft.description,
                "p_photo_base64" to photo?.let { Base64.getEncoder().encodeToString(it) }
            )).trim().toLong()
        }

        override fun advance(report: Report, next: Status, note: String, finalReview: FinalReview?, photo: ByteArray?) {
            require((next == Status.COMPLETED) == (finalReview != null))
            data("rpc/pens_review_report", fields(
                "p_photo" to photo?.let { Base64.getEncoder().encodeToString(it) },
                "p_id" to report.id, "p_expected" to report.status.name,
                "p_next" to next.name, "p_note" to note,
                "p_final_condition" to finalReview?.condition?.name,
                "p_final_available" to finalReview?.available
            ))
        }
    }

    private fun tokenRequest(grant: String, body: JSONObject) =
        JSONObject(request("/auth/v1/token?grant_type=$grant", "POST", body))

    private fun JSONObject.tokens() = Tokens(
        getString("access_token"), getString("refresh_token"),
        System.currentTimeMillis() + getLong("expires_in") * 1000
    )

    private fun request(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        accessToken: String? = null
    ): String {
        val connection = URI.create(url + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("apikey", publishableKey)
            connection.setRequestProperty("Accept", "application/json")
            accessToken?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            body?.let {
                val bytes = it.toString().toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { stream -> stream.write(bytes) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw SupabaseResponseException(status)
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.epochMillis(key: String) = Instant.parse(getString(key)).toEpochMilli()

    private fun JSONObject.report() = Report(
        getLong("id"), getString("code"), getLong("equipment_id"), getString("equipment_name"),
        EquipmentType.valueOf(getString("equipment_type")), getString("category"), getString("location"),
        getString("description"), getString("author"), epochMillis("created_at"),
        Status.valueOf(getString("status")), getBoolean("has_photo")
    )

    private fun JSONObject.equipment() = Equipment(
        getLong("id"), getString("name"), EquipmentType.valueOf(getString("equipment_type")),
        getString("category"), getString("location"), getString("image_key"),
        Condition.valueOf(getString("condition")), getBoolean("available"), getBoolean("verified")
    )

    private fun fields(vararg values: Pair<String, Any?>) = JSONObject().apply {
        values.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
    }

    private companion object {
        const val reportColumns =
            "id,code,equipment_id,equipment_name,equipment_type,category,location,description,author,created_at,status,has_photo"
    }
}
