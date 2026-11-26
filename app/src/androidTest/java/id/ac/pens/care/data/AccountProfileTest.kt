package id.ac.pens.care.data

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class AccountProfileTest {
    @Test fun profileFollowsAccountAcrossSessions() {
        CareStore(InstrumentationRegistry.getInstrumentation().targetContext, null).use { store ->
            val staff = DemoCareSession(Role.STAFF, store)
            val admin = DemoCareSession(Role.ADMIN, store)
            val image = byteArrayOf(1, 2, 3)
            staff.saveProfile(staff.profile.copy(name = "Rini", phone = "081234", job = Job.GARDENER,
                photo = image), "rini@example.org")
            val restored = DemoCareSession(Role.STAFF, store)
            assertEquals("Rini", restored.profile.name)
            assertEquals("081234", restored.profile.phone)
            assertEquals(Job.GARDENER, restored.profile.job)
            assertArrayEquals(image, restored.profile.photo)
            assertEquals(Role.STAFF, store.roleForEmail("RINI@example.org"))
            assertEquals(admin.profile, store.profile(Role.ADMIN))
            assertTrue(runCatching { admin.saveProfile(admin.profile, "RINI@example.org") }.isFailure)
            restored.saveProfile(restored.profile.copy(photo = null), "baru@example.org")
            assertNull(store.roleForEmail("rini@example.org"))
            assertNull(store.profile(Role.STAFF).photo)
            assertEquals(Role.STAFF, store.roleForEmail("baru@example.org"))
        }
    }
}
