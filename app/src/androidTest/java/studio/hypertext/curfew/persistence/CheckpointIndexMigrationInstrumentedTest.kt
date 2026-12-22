package studio.hypertext.curfew.persistence

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Moves a version 3 database to version 4, which indexes checkpoint responses by time. */
class CheckpointIndexMigrationInstrumentedTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), CurfewDatabase::class.java)

    @Test
    fun historyIsKeptAndReadThroughTheNewIndex() {
        val name = "checkpoint-index-migration-fixture"
        helper.createDatabase(name, 3).use { database ->
            database.execSQL(
                "INSERT INTO checkpoint_responses " +
                    "(responseId, checkpointId, checkpointName, firedAt, resolvedAt, status, updatedAt, syncVersion) " +
                    "VALUES ('first', 'focus', 'Focus', 100, 110, 'ANSWERED', 110, 2)",
            )
        }
        helper.runMigrationsAndValidate(name, 4, true).use { database ->
            database.query("SELECT firedAt, syncVersion FROM checkpoint_responses WHERE responseId = 'first'").use {
                check(it.moveToFirst())
                assertEquals(100L, it.getLong(0))
                assertEquals(2L, it.getLong(1))
            }
            database
                .query(
                    "EXPLAIN QUERY PLAN SELECT * FROM checkpoint_responses " +
                        "WHERE firedAt >= 100 ORDER BY firedAt DESC",
                ).use {
                    check(it.moveToFirst())
                    val plan = it.getString(it.getColumnIndexOrThrow("detail"))
                    assertTrue(plan, "index_checkpoint_responses_firedAt" in plan)
                }
        }
    }
}
