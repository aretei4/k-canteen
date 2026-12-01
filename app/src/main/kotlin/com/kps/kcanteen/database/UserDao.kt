package com.kps.kcanteen.database

import android.content.ContentValues
import com.kps.kcanteen.database.DbContract.User as U
import com.kps.kcanteen.model.Role
import com.kps.kcanteen.model.User
import com.kps.kcanteen.util.PinUtil

class UserDao(private val helper: AppDatabase) {

    private fun map(c: android.database.Cursor) = User(
        id = c.long(U.ID),
        name = c.str(U.NAME),
        mobile = c.str(U.MOBILE),
        pinHash = c.str(U.PIN_HASH),
        role = Role.from(c.str(U.ROLE)),
        active = c.bool(U.ACTIVE, true),
        createdAt = c.long(U.CREATED_AT)
    )

    /** Owner first, then cashiers by name — the owner signs in most often. */
    fun activeUsers(): List<User> = helper.readableDatabase.query(
        DbContract.TABLE_USER, null, "${U.ACTIVE}=1", null, null, null,
        "CASE ${U.ROLE} WHEN 'OWNER' THEN 0 ELSE 1 END ASC, ${U.NAME} ASC"
    ).mapAll { map(it) }

    fun all(): List<User> = helper.readableDatabase
        .query(DbContract.TABLE_USER, null, null, null, null, null, "${U.NAME} ASC")
        .mapAll { map(it) }

    fun byId(id: Long): User? = helper.readableDatabase
        .query(DbContract.TABLE_USER, null, "${U.ID}=?", arrayOf(id.toString()), null, null, null)
        .firstOrNull { map(it) }

    fun owner(): User? = helper.readableDatabase.query(
        DbContract.TABLE_USER, null, "${U.ROLE}='OWNER' AND ${U.ACTIVE}=1",
        null, null, null, "${U.ID} ASC", "1"
    ).firstOrNull { map(it) }

    fun count(): Int = helper.readableDatabase
        .rawQuery("SELECT COUNT(*) FROM ${DbContract.TABLE_USER}", null)
        .firstOrNull { it.getInt(0) } ?: 0

    fun create(name: String, mobile: String, pin: String, role: Role): Long =
        helper.writableDatabase.insert(DbContract.TABLE_USER, null, ContentValues().apply {
            put(U.NAME, name)
            put(U.MOBILE, mobile)
            put(U.PIN_HASH, PinUtil.hash(pin))
            put(U.ROLE, role.name)
            put(U.ACTIVE, 1)
            put(U.CREATED_AT, System.currentTimeMillis())
        })

    fun rename(id: Long, name: String, mobile: String) {
        helper.writableDatabase.update(
            DbContract.TABLE_USER,
            ContentValues().apply { put(U.NAME, name); put(U.MOBILE, mobile) },
            "${U.ID}=?", arrayOf(id.toString())
        )
    }

    fun changePin(id: Long, pin: String) {
        helper.writableDatabase.update(
            DbContract.TABLE_USER,
            ContentValues().apply { put(U.PIN_HASH, PinUtil.hash(pin)) },
            "${U.ID}=?", arrayOf(id.toString())
        )
    }

    fun setActive(id: Long, active: Boolean) {
        helper.writableDatabase.update(
            DbContract.TABLE_USER,
            ContentValues().apply { put(U.ACTIVE, active.toInt()) },
            "${U.ID}=?", arrayOf(id.toString())
        )
    }

    fun verifyPin(userId: Long, pin: String): Boolean =
        PinUtil.verify(pin, byId(userId)?.pinHash)

    /** True when `pin` is the owner's PIN — the gate on cancels and discounts. */
    fun verifyOwnerPin(pin: String): Boolean {
        val owners = helper.readableDatabase.query(
            DbContract.TABLE_USER, null, "${U.ROLE}='OWNER' AND ${U.ACTIVE}=1",
            null, null, null, null
        ).mapAll { map(it) }
        return owners.any { PinUtil.verify(pin, it.pinHash) }
    }
}
