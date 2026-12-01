package com.kps.kcanteen.util

import android.content.Context

/** Small, non-sensitive session state. Business data lives in SQLite. */
class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("kcanteen", Context.MODE_PRIVATE)

    var currentUserId: Long
        get() = sp.getLong(K_USER, 0L)
        set(v) = sp.edit().putLong(K_USER, v).apply()

    var lastBackupAt: Long
        get() = sp.getLong(K_BACKUP, 0L)
        set(v) = sp.edit().putLong(K_BACKUP, v).apply()

    var lastBackupPath: String
        get() = sp.getString(K_BACKUP_PATH, "").orEmpty()
        set(v) = sp.edit().putString(K_BACKUP_PATH, v).apply()

    /** Set while a cashier is signed in; cleared on logout. */
    fun signOut() = sp.edit().remove(K_USER).apply()

    companion object {
        private const val K_USER = "current_user"
        private const val K_BACKUP = "last_backup_at"
        private const val K_BACKUP_PATH = "last_backup_path"
    }
}
