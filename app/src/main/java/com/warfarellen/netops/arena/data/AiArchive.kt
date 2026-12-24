package com.warfarellen.netops.arena.data

import com.warfarellen.netops.arena.data.local.AiArchiveEntity
import com.warfarellen.netops.arena.data.local.NetOpsDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Paid answers of a model that are not learning content, so they have no table of their own. */
enum class ArchiveKind {
    INCIDENT, SUPPORT, INTERVIEW,

    /** Explanations of packets and protocol steps: the same question gets the saved answer. */
    EXPLANATION,
    HORIZON
}

data class ArchivedItem(
    val id: String,
    val title: String,
    /** False when the player can go on from where they stopped. */
    val isDone: Boolean,
    val updatedAtMillis: Long
)

/** Keeps answers of a model between launches, so that opening them again costs nothing. */
interface AiArchive {
    /** The newest first. */
    fun items(kind: ArchiveKind): Flow<List<ArchivedItem>>
    /** The saved texts themselves, the newest first; only for kinds with short ones. */
    fun texts(kind: ArchiveKind): Flow<List<String>>
    suspend fun read(kind: ArchiveKind, id: String): String?
    suspend fun save(kind: ArchiveKind, id: String, title: String, payload: String, isDone: Boolean = true)
    suspend fun delete(kind: ArchiveKind, id: String)

    object None : AiArchive {
        override fun items(kind: ArchiveKind): Flow<List<ArchivedItem>> = emptyFlow()
        override fun texts(kind: ArchiveKind): Flow<List<String>> = emptyFlow()
        override suspend fun read(kind: ArchiveKind, id: String): String? = null
        override suspend fun save(kind: ArchiveKind, id: String, title: String, payload: String, isDone: Boolean) = Unit
        override suspend fun delete(kind: ArchiveKind, id: String) = Unit
    }
}

internal class RoomAiArchive(private val dao: NetOpsDao, private val now: () -> Long = System::currentTimeMillis) : AiArchive {
    override fun items(kind: ArchiveKind) = dao.observeAiArchive(kind.name)
    override fun texts(kind: ArchiveKind) = dao.observeAiArchiveTexts(kind.name)
    override suspend fun read(kind: ArchiveKind, id: String) = dao.getAiArchive(kind.name, id)

    override suspend fun save(kind: ArchiveKind, id: String, title: String, payload: String, isDone: Boolean) {
        dao.saveAiArchive(AiArchiveEntity(kind.name, id, title, payload, isDone, now()))
        dao.trimAiArchive(kind.name, if (kind == ArchiveKind.EXPLANATION) MAX_EXPLANATIONS else MAX_ITEMS)
    }

    override suspend fun delete(kind: ArchiveKind, id: String) = dao.deleteAiArchive(kind.name, id)

    private companion object {
        const val MAX_ITEMS = 50
        const val MAX_EXPLANATIONS = 300
    }
}
