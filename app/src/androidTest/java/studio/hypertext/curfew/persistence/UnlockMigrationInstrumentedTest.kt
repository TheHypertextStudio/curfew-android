package studio.hypertext.curfew.persistence

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Moves a version 4 database to version 5, which adds the early unlocks. */
class UnlockMigrationInstrumentedTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), CurfewDatabase::class.java)

    @Test
    fun alarmReasonsSurviveAddingEarlyUnlocks() {
        val name = "unlock-migration-fixture"
        helper.createDatabase(name, 4).use { database ->
            database.execSQL("INSERT INTO alarm_recovery_audit VALUES ('recovery','morning','Fixture recovery',123)")
        }
        helper.runMigrationsAndValidate(name, 5, true).use { database ->
            database.query("SELECT reason FROM alarm_recovery_audit WHERE requestId = 'recovery'").use {
                check(it.moveToFirst())
                assertEquals("Fixture recovery", it.getString(0))
            }
            database.query("SELECT COUNT(*) FROM unlocks").use {
                check(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
        }
    }
}
