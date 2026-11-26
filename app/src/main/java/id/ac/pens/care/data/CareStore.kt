package id.ac.pens.care.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class CareStore(context: Context, databaseName: String? = "pens-care.db") : SQLiteOpenHelper(context, databaseName, null, 5) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE equipment (
                id INTEGER PRIMARY KEY, name TEXT NOT NULL, equipment_type TEXT NOT NULL DEFAULT 'OTHER',
                category TEXT NOT NULL,
                location TEXT NOT NULL, image_key TEXT NOT NULL, condition TEXT NOT NULL,
                available INTEGER NOT NULL CHECK(available IN (0, 1)),
                verified INTEGER NOT NULL DEFAULT 0 CHECK(verified IN (0, 1))
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE reports (
                id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT UNIQUE, draft_key TEXT UNIQUE,
                equipment_id INTEGER NOT NULL REFERENCES equipment(id),
                equipment_name TEXT NOT NULL, equipment_type TEXT NOT NULL DEFAULT 'OTHER',
                category TEXT NOT NULL, location TEXT NOT NULL,
                description TEXT NOT NULL, author TEXT NOT NULL, created_at INTEGER NOT NULL,
                status TEXT NOT NULL, photo BLOB
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE status_events (
                id INTEGER PRIMARY KEY, report_id INTEGER NOT NULL REFERENCES reports(id),
                status TEXT NOT NULL, at INTEGER NOT NULL, actor TEXT NOT NULL, note TEXT NOT NULL,
                final_condition TEXT, final_available INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX report_equipment ON reports(equipment_id)")
        db.execSQL("CREATE INDEX events_by_report ON status_events(report_id)")
        createProfiles(db)
        createReviewTables(db)
        seed(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion in 1..4 && newVersion in 2..5)
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE equipment ADD COLUMN equipment_type TEXT NOT NULL DEFAULT 'OTHER'")
            db.execSQL("ALTER TABLE reports ADD COLUMN equipment_type TEXT NOT NULL DEFAULT 'OTHER'")
            mapOf(
                "pruner" to EquipmentType.CUTTING,
                "hose" to EquipmentType.WATERING,
                "broom" to EquipmentType.SWEEPING,
                "ladder" to EquipmentType.ACCESS
            ).forEach { (key, type) ->
                db.execSQL("UPDATE equipment SET equipment_type = ? WHERE image_key = ?", arrayOf(type.name, key))
            }
            db.execSQL(
                "UPDATE reports SET equipment_type = " +
                    "(SELECT equipment_type FROM equipment WHERE equipment.id = reports.equipment_id)"
            )
        }
        if (oldVersion < 3 && newVersion >= 3) {
            db.execSQL("ALTER TABLE equipment ADD COLUMN verified INTEGER NOT NULL DEFAULT 0 CHECK(verified IN (0, 1))")
            db.execSQL("ALTER TABLE status_events ADD COLUMN final_condition TEXT")
            db.execSQL("ALTER TABLE status_events ADD COLUMN final_available INTEGER")
            // Preserve legacy manual results and equipment with a completed review.
            db.execSQL("""
                UPDATE equipment SET verified = 1
                WHERE condition != 'INSPECTION' OR available = 1
                   OR EXISTS (SELECT 1 FROM reports WHERE equipment_id = equipment.id AND status = 'COMPLETED')
            """.trimIndent())
        }
        if (oldVersion < 4 && newVersion >= 4) createProfiles(db)
        if (newVersion >= 5) createReviewTables(db)
    }

    private fun createReviewTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE equipment_photos(equipment_id INTEGER PRIMARY KEY REFERENCES equipment(id), photo BLOB NOT NULL)")
        db.execSQL("CREATE TABLE feedback(id INTEGER PRIMARY KEY, sender TEXT NOT NULL, message TEXT NOT NULL, at INTEGER NOT NULL)")
    }

    internal fun equipmentPhoto(id: Long): ByteArray? = readableDatabase.rawQuery(
        """SELECT COALESCE((SELECT photo FROM equipment_photos WHERE equipment_id=?),
            (SELECT photo FROM reports WHERE equipment_id=? AND photo IS NOT NULL ORDER BY id LIMIT 1))""",
        arrayOf(id.toString(), id.toString())
    ).use { it.moveToFirst(); it.getBlob(0) }

    internal fun sendFeedback(role: Role, message: String) {
        require(role == Role.STAFF && message.trim().length in 1..2000)
        writableDatabase.insertOrThrow("feedback", null, ContentValues().apply {
            put("sender", profile(role).name)
            put("message", message.trim())
            put("at", System.currentTimeMillis())
        })
    }

    internal fun feedback(role: Role): List<Feedback> {
        require(role == Role.ADMIN)
        return readableDatabase.rawQuery("SELECT message,sender,at FROM feedback ORDER BY at DESC,id DESC", null).use {
            buildList { while (it.moveToNext()) add(Feedback(it.getString(0), it.getString(1), it.getLong(2))) }
        }
    }

    private fun createProfiles(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE profiles (
            account TEXT PRIMARY KEY, name TEXT NOT NULL, email TEXT COLLATE NOCASE UNIQUE,
            phone TEXT NOT NULL, job TEXT, photo BLOB)""")
    }

    internal fun profile(role: Role): AccountProfile =
        readableDatabase.rawQuery("SELECT name,email,phone,job,photo FROM profiles WHERE account=?", arrayOf(role.username)).use {
            if (it.moveToFirst()) AccountProfile(it.getString(0), it.getString(1).orEmpty(), it.getString(2),
                it.getString(3)?.let(Job::valueOf), it.getBlob(4))
            else AccountProfile(role.displayName)
        }

    internal fun roleForEmail(email: String): Role? =
        readableDatabase.rawQuery("SELECT account FROM profiles WHERE email=?", arrayOf(email.trim())).use { row ->
            if (row.moveToFirst()) Role.entries.find { it.username == row.getString(0) } else null
        }

    internal fun saveProfile(role: Role, value: AccountProfile) {
        writableDatabase.inTransaction { db ->
            val values = ContentValues().apply {
                put("account", role.username)
                put("name", value.name)
                put("email", value.email.ifBlank { null })
                put("phone", value.phone)
                put("job", value.job?.name)
                put("photo", value.photo)
            }
            if (db.update("profiles", values, "account=?", arrayOf(role.username)) == 0)
                db.insertOrThrow("profiles", null, values)
        }
    }

    fun snapshot(role: Role): CareSnapshot {
        val db = readableDatabase
        val equipment = db.rawQuery("SELECT * FROM equipment ORDER BY id", null).use {
            buildList { while (it.moveToNext()) add(it.equipment()) }
        }
        val predicate = if (role == Role.ADMIN) "" else " WHERE author = ?"
        val args = if (role == Role.ADMIN) null else arrayOf(role.username)
        val reports = db.rawQuery(
            "SELECT $reportColumns FROM reports$predicate ORDER BY id DESC", args
        ).use {
            buildList { while (it.moveToNext()) add(it.report()) }
        }
        return CareSnapshot(equipment, reports)
    }

    fun detail(role: Role, id: Long): ReportDetail {
        val db = readableDatabase
        val predicate = if (role == Role.ADMIN) "" else " AND author = ?"
        val args = if (role == Role.ADMIN) arrayOf(id.toString()) else arrayOf(id.toString(), role.username)
        val (report, photo) = db.rawQuery(
            "SELECT $reportColumns, photo FROM reports WHERE id = ?$predicate", args
        ).use {
            check(it.moveToFirst()) { "Laporan tidak ditemukan." }
            it.report() to it.getBlob(it.getColumnIndexOrThrow("photo"))
        }
        val timeline = db.rawQuery(
            "SELECT status, at, actor, note, final_condition, final_available FROM status_events WHERE report_id = ? ORDER BY id",
            arrayOf(id.toString())
        ).use {
            buildList {
                while (it.moveToNext()) {
                    add(StatusEvent(Status.valueOf(it.getString(0)), it.getLong(1), it.getString(2), it.getString(3),
                        if (it.isNull(4)) null else FinalReview(Condition.valueOf(it.getString(4)), it.getInt(5) == 1)))
                }
            }
        }
        return ReportDetail(report, timeline, photo)
    }

    fun photo(role: Role, id: Long): ByteArray? {
        val predicate = if (role == Role.ADMIN) "" else " AND author = ?"
        val args = if (role == Role.ADMIN) arrayOf(id.toString()) else arrayOf(id.toString(), role.username)
        return readableDatabase.rawQuery("SELECT photo FROM reports WHERE id = ?$predicate", args).use {
            if (it.moveToFirst()) it.getBlob(0) else null
        }
    }

    fun submit(role: Role, draftKey: String, draft: ReportDraft, photo: ByteArray?): Long {
        require(role == Role.STAFF)
        val clean = draft.copy(
            equipmentName = draft.equipmentName.trim(),
            category = draft.category.trim(),
            location = draft.location.trim(),
            description = draft.description.trim()
        )
        require(clean.equipmentName.length in 1..80)
        require(clean.category.length in 1..80)
        require(clean.location.length in 1..90)
        require(clean.description.length in 1..500)
        require(photo == null || photo.size in 1..MAX_PHOTO_BYTES)
        return writableDatabase.inTransaction { db ->
            val existing = db.rawQuery("SELECT id FROM reports WHERE draft_key = ?", arrayOf(draftKey)).use {
                if (it.moveToFirst()) it.getLong(0) else null
            }
            if (existing != null) return@inTransaction existing

            val itemId = findOrAddEquipment(db, clean)
            insertReport(db, itemId, clean, role, System.currentTimeMillis(), photo, draftKey)
        }
    }

    private fun findOrAddEquipment(db: SQLiteDatabase, draft: ReportDraft): Long {
        val existing = db.rawQuery(
            "SELECT id, name, location FROM equipment WHERE equipment_type = ? ORDER BY id",
            arrayOf(draft.equipmentType.name)
        ).use { rows ->
            var match: Long? = null
            while (rows.moveToNext()) {
                if (rows.getString(1).equals(draft.equipmentName, ignoreCase = true) &&
                    rows.getString(2).equals(draft.location, ignoreCase = true)
                ) {
                    match = rows.getLong(0)
                    break
                }
            }
            match
        }
        return existing ?: db.insertOrThrow("equipment", null, ContentValues().apply {
            put("name", draft.equipmentName)
            put("equipment_type", draft.equipmentType.name)
            put("category", draft.category)
            put("location", draft.location)
            put("image_key", "")
            put("condition", Condition.INSPECTION.name)
            put("available", 0)
        })
    }

    fun advance(
        role: Role, id: Long, next: Status, note: String,
        finalReview: FinalReview? = null, expected: Status? = null, photo: ByteArray? = null
    ) {
        require(role == Role.ADMIN)
        require((next == Status.COMPLETED) == (finalReview != null)) { "Pilih kondisi akhir dan ketersediaan untuk menyelesaikan laporan." }
        val cleanNote = note.trim()
        require(cleanNote.length <= 300)
        require(next != Status.REJECTED || cleanNote.isNotBlank()) { "Isi alasan penolakan." }
        writableDatabase.inTransaction { db ->
            val (current, equipmentId) = db.rawQuery("SELECT status, equipment_id FROM reports WHERE id = ?", arrayOf(id.toString())).use {
                check(it.moveToFirst()) { "Laporan tidak ditemukan." }
                Status.valueOf(it.getString(0)) to it.getLong(1)
            }
            check(expected == null || expected == current) { "Status laporan sudah berubah." }
            require(next in current.next()) { "Status berubah. Buka kembali laporan untuk melihat status terbaru." }
            check(db.update("reports", ContentValues().apply { put("status", next.name) }, "id = ?", arrayOf(id.toString())) == 1)
            insertEvent(db, id, next, System.currentTimeMillis(), role, cleanNote, finalReview)
            if (photo != null) {
                require(photo.size in 1..MAX_PHOTO_BYTES)
                db.execSQL("INSERT OR REPLACE INTO equipment_photos(equipment_id,photo) VALUES(?,?)", arrayOf(equipmentId, photo))
            }
            if (finalReview != null) {
                check(db.update("equipment", ContentValues().apply {
                    put("condition", finalReview.condition.name)
                    put("available", if (finalReview.available) 1 else 0)
                    put("verified", 1)
                }, "id = ?", arrayOf(equipmentId.toString())) == 1)
            }
        }
    }

    private fun seed(db: SQLiteDatabase) {
        val items = listOf(
            Equipment(1, "Gunting Pangkas", EquipmentType.CUTTING, "Peralatan Kebun", "Taman Gedung D4", "pruner", Condition.DAMAGED, true),
            Equipment(2, "Selang Air", EquipmentType.WATERING, "Peralatan Kebun", "Area Parkir Timur", "hose", Condition.INSPECTION, true),
            Equipment(3, "Sapu", EquipmentType.SWEEPING, "Peralatan Kebersihan", "Gedung D3", "broom", Condition.GOOD, true),
            Equipment(4, "Tangga", EquipmentType.ACCESS, "Peralatan Umum", "Gedung D4", "ladder", Condition.GOOD, false)
        )
        items.forEach { item ->
            db.insertOrThrow("equipment", null, ContentValues().apply {
                put("id", item.id)
                put("name", item.name)
                put("equipment_type", item.type.name)
                put("category", item.category)
                put("location", item.location)
                put("image_key", item.imageKey)
                put("condition", item.condition.name)
                put("available", if (item.available) 1 else 0)
                put("verified", 1)
            })
        }

        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val broom = items[2]
        val completedAt = now - 48 * hour
        val completed = insertReport(db, broom.id, broom.exampleDraft("Gagang sapu longgar saat dipakai."), Role.STAFF, completedAt)
        val completedSteps = listOf(Status.REVIEW, Status.APPROVED, Status.REPAIR, Status.COMPLETED)
        completedSteps.forEachIndexed { index, status ->
            insertEvent(
                db, completed, status, completedAt + (index + 1) * hour, Role.ADMIN,
                if (status == Status.COMPLETED) "Gagang telah dikencangkan dan diperiksa." else ""
            )
        }
        db.update("reports", ContentValues().apply { put("status", Status.COMPLETED.name) }, "id = ?", arrayOf(completed.toString()))

        val pruner = items[0]
        insertReport(db, pruner.id, pruner.exampleDraft("Pegangan retak dan sulit digenggam."), Role.STAFF, now - 8 * hour)
        val hose = items[1]
        val review = insertReport(db, hose.id, hose.exampleDraft("Sambungan selang bocor saat digunakan."), Role.STAFF, now - 4 * hour)
        insertEvent(db, review, Status.REVIEW, now - 2 * hour, Role.ADMIN, "Sambungan selang akan diperiksa.")
        db.update("reports", ContentValues().apply { put("status", Status.REVIEW.name) }, "id = ?", arrayOf(review.toString()))
    }

    private fun Equipment.exampleDraft(description: String) =
        ReportDraft(name, type, category, location, description)

    private fun insertReport(
        db: SQLiteDatabase, equipmentId: Long, draft: ReportDraft,
        role: Role, at: Long, photo: ByteArray? = null, draftKey: String? = null
    ): Long {
        val id = db.insertOrThrow("reports", null, ContentValues().apply {
            put("draft_key", draftKey)
            put("equipment_id", equipmentId)
            put("equipment_name", draft.equipmentName)
            put("equipment_type", draft.equipmentType.name)
            put("category", draft.category)
            put("location", draft.location)
            put("description", draft.description)
            put("author", role.username)
            put("created_at", at)
            put("status", Status.SUBMITTED.name)
            put("photo", photo)
        })
        val year = Instant.ofEpochMilli(at).atZone(ZoneId.of("Asia/Jakarta")).year
        val code = String.format(Locale.ROOT, "PC-%04d-%03d", year, id)
        check(db.update("reports", ContentValues().apply { put("code", code) }, "id = ?", arrayOf(id.toString())) == 1)
        insertEvent(db, id, Status.SUBMITTED, at, role, "")
        return id
    }

    private fun insertEvent(db: SQLiteDatabase, id: Long, status: Status, at: Long, role: Role, note: String, finalReview: FinalReview? = null) {
        db.insertOrThrow("status_events", null, ContentValues().apply {
            put("report_id", id)
            put("status", status.name)
            put("at", at)
            put("actor", role.displayName)
            put("note", note)
            put("final_condition", finalReview?.condition?.name)
            if (finalReview != null) put("final_available", if (finalReview.available) 1 else 0)
        })
    }

    private fun Cursor.equipment() = Equipment(
        number("id"), string("name"), EquipmentType.valueOf(string("equipment_type")),
        string("category"), string("location"), string("image_key"),
        Condition.valueOf(string("condition")), number("available") == 1L, number("verified") == 1L
    )

    private fun Cursor.report() = Report(
        number("id"), string("code"), number("equipment_id"), string("equipment_name"),
        EquipmentType.valueOf(string("equipment_type")), string("category"),
        string("location"), string("description"), string("author"), number("created_at"),
        Status.valueOf(string("status")), number("has_photo") == 1L
    )

    private fun Cursor.string(name: String) = getString(getColumnIndexOrThrow(name))
    private fun Cursor.number(name: String) = getLong(getColumnIndexOrThrow(name))

    private inline fun <T> SQLiteDatabase.inTransaction(block: (SQLiteDatabase) -> T): T {
        beginTransaction()
        try {
            return block(this).also { setTransactionSuccessful() }
        } finally {
            endTransaction()
        }
    }

    companion object {
        const val MAX_PHOTO_BYTES = 768 * 1024
        private const val reportColumns =
            "id, code, equipment_id, equipment_name, equipment_type, category, location, description, author, created_at, status, " +
                "(photo IS NOT NULL) AS has_photo"
    }
}
