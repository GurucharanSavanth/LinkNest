package com.linknest.core.data.storage

import android.content.Context
import java.io.File

object LinkNestStorage {
    private const val ICON_CACHE_DIR = "icon-cache"
    private const val BACKUP_STAGING_DIR = "backup-staging"

    fun iconCacheDirectory(context: Context): File =
        File(context.filesDir, ICON_CACHE_DIR)

    fun backupStagingDirectory(context: Context): File =
        File(context.filesDir, BACKUP_STAGING_DIR)
}
