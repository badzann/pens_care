package id.ac.pens.care.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FinalReviewTest {
    private lateinit var store: CareStore

    @Before fun setUp() {
        store = CareStore(InstrumentationRegistry.getInstrumentation().targetContext, null)
    }

    @After fun tearDown() = store.close()

    private fun submit(name: String = "Alat Uji"): Long = store.submit(
        Role.STAFF, UUID.randomUUID().toString(),
        ReportDraft(name, EquipmentType.OTHER, "Pengujian", "Lokasi Uji", "Kerusakan uji"), null
    )

    private fun equipment(id: Long): Equipment {
        val report = store.detail(Role.ADMIN, id).report
        return store.snapshot(Role.ADMIN).equipment.single { it.id == report.equipmentId }
    }

    private fun prepareCompletion(id: Long) {
        listOf(Status.REVIEW, Status.APPROVED, Status.REPAIR).forEach {
            store.advance(Role.ADMIN, id, it, "")
        }
    }

    @Test fun versionTwoMigrationPreservesLegacyResults() {
        android.database.sqlite.SQLiteDatabase.create(null as android.database.sqlite.SQLiteDatabase.CursorFactory?).use { db ->
            db.execSQL("CREATE TABLE equipment(id INTEGER PRIMARY KEY, condition TEXT, available INTEGER)")
            db.execSQL("CREATE TABLE reports(id INTEGER PRIMARY KEY, equipment_id INTEGER, status TEXT)")
            db.execSQL("CREATE TABLE status_events(id INTEGER PRIMARY KEY, status TEXT)")
            db.execSQL("INSERT INTO equipment VALUES (1, 'INSPECTION', 0), (2, 'GOOD', 1), (3, 'INSPECTION', 0)")
            db.execSQL("INSERT INTO reports VALUES (1, 1, 'SUBMITTED'), (2, 3, 'COMPLETED')")
            store.onUpgrade(db, 2, 3)
            db.rawQuery("SELECT condition, available, verified FROM equipment ORDER BY id", null).use {
                assertTrue(it.moveToNext())
                assertEquals("INSPECTION", it.getString(0))
                assertEquals(0, it.getInt(1))
                assertEquals(0, it.getInt(2))
                assertTrue(it.moveToNext())
                assertEquals("GOOD", it.getString(0))
                assertEquals(1, it.getInt(1))
                assertEquals(1, it.getInt(2))
                assertTrue(it.moveToNext())
                assertEquals("INSPECTION", it.getString(0))
                assertEquals(0, it.getInt(1))
                assertEquals(1, it.getInt(2))
            }
        }
    }

    @Test fun newEquipmentWithActiveReportIsUnverified() {
        val before = store.snapshot(Role.ADMIN)
        val id = submit()
        assertFalse(equipment(id).verified)
        assertEquals(Status.SUBMITTED, store.detail(Role.STAFF, id).report.status)
        assertEquals(before.equipment, store.snapshot(Role.ADMIN).equipment.filter { it.id != equipment(id).id })
        assertEquals(before.reports, store.snapshot(Role.ADMIN).reports.filter { it.id != id })
    }

    @Test fun rejectionPreservesVerifiedEquipmentAndOtherReports() {
        val id = submit()
        prepareCompletion(id)
        store.advance(Role.ADMIN, id, Status.COMPLETED, "", FinalReview(Condition.GOOD, true))
        val reviewed = equipment(id)
        val rejected = submit()
        val before = store.snapshot(Role.ADMIN)
        store.advance(Role.ADMIN, rejected, Status.REVIEW, "")
        store.advance(Role.ADMIN, rejected, Status.REJECTED, "Tidak ditemukan kerusakan")
        assertEquals(reviewed, equipment(rejected))
        assertEquals(before.equipment, store.snapshot(Role.ADMIN).equipment)
        assertEquals(before.reports.filter { it.id != rejected }, store.snapshot(Role.ADMIN).reports.filter { it.id != rejected })
        assertEquals(Status.REJECTED, store.detail(Role.ADMIN, rejected).timeline.last().status)
    }

    @Test fun rejectionOfNewEquipmentDoesNotVerifyIt() {
        val id = submit()
        store.advance(Role.ADMIN, id, Status.REVIEW, "")
        store.advance(Role.ADMIN, id, Status.REJECTED, "Laporan tidak valid")
        assertFalse(equipment(id).verified)
    }

    @Test fun completionStoresBothAvailabilityChoicesAndHistory() {
        listOf(true, false).forEach { available ->
            val id = submit("Alat $available")
            prepareCompletion(id)
            val before = store.snapshot(Role.ADMIN)
            val result = FinalReview(if (available) Condition.GOOD else Condition.DAMAGED, available)
            store.advance(Role.ADMIN, id, Status.COMPLETED, "Hasil pemeriksaan", result, Status.REPAIR)
            val item = equipment(id)
            assertTrue(item.verified)
            assertEquals(result.condition, item.condition)
            assertEquals(result.available, item.available)
            val detail = store.detail(Role.STAFF, id)
            assertEquals(Status.COMPLETED, detail.report.status)
            assertEquals(result, detail.timeline.last().finalReview)
            assertEquals(before.equipment.filter { it.id != item.id }, store.snapshot(Role.ADMIN).equipment.filter { it.id != item.id })
            assertEquals(before.reports.filter { it.id != id }, store.snapshot(Role.ADMIN).reports.filter { it.id != id })
        }
    }

    @Test fun missingFinalReviewAndStaleStatusAreRejectedWithoutChanges() {
        val id = submit()
        prepareCompletion(id)
        val before = store.snapshot(Role.ADMIN)
        val history = store.detail(Role.ADMIN, id).timeline
        assertTrue(runCatching { store.advance(Role.ADMIN, id, Status.COMPLETED, "") }.isFailure)
        assertTrue(runCatching {
            store.advance(Role.ADMIN, id, Status.COMPLETED, "", FinalReview(Condition.GOOD, true), Status.APPROVED)
        }.isFailure)
        assertTrue(runCatching {
            store.advance(Role.STAFF, id, Status.COMPLETED, "", FinalReview(Condition.GOOD, true))
        }.isFailure)
        assertEquals(before, store.snapshot(Role.ADMIN))
        assertEquals(history, store.detail(Role.ADMIN, id).timeline)
    }

    @Test fun equipmentWriteFailureRollsBackReportAndHistory() {
        val id = submit()
        prepareCompletion(id)
        val before = store.snapshot(Role.ADMIN)
        val history = store.detail(Role.ADMIN, id).timeline
        store.writableDatabase.execSQL("""
            CREATE TRIGGER fail_review BEFORE UPDATE ON equipment
            BEGIN SELECT RAISE(ABORT, 'test failure'); END
        """.trimIndent())
        assertTrue(runCatching {
            store.advance(Role.ADMIN, id, Status.COMPLETED, "", FinalReview(Condition.GOOD, true))
        }.isFailure)
        assertEquals(before, store.snapshot(Role.ADMIN))
        assertEquals(history, store.detail(Role.ADMIN, id).timeline)
    }
}
