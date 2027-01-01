package com.linknest.core.data.repository

import androidx.room.withTransaction
import com.linknest.core.data.mapper.asTagModel
import com.linknest.core.database.LinkNestDatabase
import com.linknest.core.database.dao.TagDao
import com.linknest.core.database.entity.TagEntity
import com.linknest.core.model.TagModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class OfflineFirstTagRepository @Inject constructor(
    private val database: LinkNestDatabase,
    private val tagDao: TagDao,
) : TagRepository {
    override fun observeTags(): Flow<List<TagModel>> =
        tagDao.observeTags().map { rows -> rows.map { it.asTagModel() } }

    override suspend fun ensureTags(names: List<String>): List<TagModel> =
        database.withTransaction {
            val result = mutableListOf<TagModel>()
            names.map(String::trim)
                .filter(String::isNotEmpty)
                .distinctBy(String::lowercase)
                .forEach { rawName ->
                    val normalizedName = rawName.replaceFirstChar { char ->
                        if (char.isLowerCase()) char.titlecase() else char.toString()
                    }
                    val existing = tagDao.getTagByName(normalizedName)
                    val tagId = existing?.id ?: run {
                        val insertedId = tagDao.insertTag(TagEntity(name = normalizedName))
                        if (insertedId > 0) insertedId else tagDao.getTagByName(normalizedName)?.id ?: 0L
                    }
                    if (tagId > 0) {
                        result += TagModel(id = tagId, name = normalizedName)
                    }
                }
            result
        }
}
