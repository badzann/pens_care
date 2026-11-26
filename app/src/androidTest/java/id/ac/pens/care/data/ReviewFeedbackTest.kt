package id.ac.pens.care.data

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ReviewFeedbackTest {
    @Test fun photosFeedbackAndNameOnlyChanges() {
        CareStore(InstrumentationRegistry.getInstrumentation().targetContext, null).use { db ->
            val staff = DemoCareSession(Role.STAFF, db)
            val admin = DemoCareSession(Role.ADMIN, db)
            for (session in listOf(staff, admin)) {
                val name = "Nama ${session.role.name}"
                session.saveProfile(session.profile.copy(name = name), session.profile.email)
                val signedInAgain = DemoCareSession(session.role, db)
                assertEquals(name, signedInAgain.profile.name)
                assertEquals(session.role, signedInAgain.role)
            }
            staff.sendFeedback("Pertama")
            staff.sendFeedback("Kedua")
            assertEquals(listOf("Kedua", "Pertama"), admin.feedback().map { it.message })
            assertEquals(staff.profile.name, admin.feedback().first().sender)
            assertTrue(runCatching { staff.feedback() }.isFailure)
            assertTrue(runCatching { admin.sendFeedback("Pesan") }.isFailure)
            assertTrue(runCatching { staff.sendFeedback("  ") }.isFailure)
            val original = byteArrayOf(1, 2, 3)
            val replacement = byteArrayOf(4, 5, 6)
            val id = staff.submit(UUID.randomUUID().toString(), ReportDraft("Uji", EquipmentType.OTHER, "Umum", "Lab", "Rusak"), original)
            val report = admin.detail(id).report
            assertArrayEquals(original, admin.equipmentPhoto(report.equipmentId))
            admin.advance(report, Status.REVIEW, "", photo = replacement)
            assertArrayEquals(replacement, staff.equipmentPhoto(report.equipmentId))
            admin.advance(admin.detail(id).report, Status.APPROVED, "")
            assertArrayEquals(replacement, admin.equipmentPhoto(report.equipmentId))
            assertArrayEquals(original, staff.photo(id))
        }
    }
}
