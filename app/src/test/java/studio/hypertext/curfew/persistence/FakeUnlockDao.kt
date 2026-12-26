package studio.hypertext.curfew.persistence

/** An in-memory [UnlockDao] that ignores a second copy of an ID, as the Room table does. */
internal class FakeUnlockDao : UnlockDao {
    private val rows = linkedMapOf<String, UnlockEntity>()

    override suspend fun insertNew(unlocks: List<UnlockEntity>) {
        unlocks.forEach { rows.putIfAbsent(it.unlockId, it) }
    }

    override suspend fun all(): List<UnlockEntity> = rows.values.sortedByDescending { it.startsAt }
}
