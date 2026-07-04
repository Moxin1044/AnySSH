package com.moxin1044.anyssh.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * SQLite 数据库：主机与端口转发规则
 */
class DbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "anyssh.db"
        private const val DB_VERSION = 1

        const val T_HOST = "hosts"
        const val T_FORWARD = "forwards"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $T_HOST (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                host TEXT NOT NULL,
                port INTEGER NOT NULL DEFAULT 22,
                username TEXT NOT NULL,
                authType INTEGER NOT NULL DEFAULT 0,
                password TEXT,
                privateKey TEXT,
                passphrase TEXT,
                lastConnected INTEGER NOT NULL DEFAULT 0,
                colorIndex INTEGER NOT NULL DEFAULT 0,
                createdAt INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $T_FORWARD (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                hostId INTEGER NOT NULL,
                name TEXT NOT NULL,
                type INTEGER NOT NULL DEFAULT 0,
                localHost TEXT NOT NULL DEFAULT '127.0.0.1',
                localPort INTEGER NOT NULL,
                remoteHost TEXT NOT NULL DEFAULT '127.0.0.1',
                remotePort INTEGER NOT NULL DEFAULT 0,
                createdAt INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(hostId) REFERENCES $T_HOST(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $T_FORWARD")
        db.execSQL("DROP TABLE IF EXISTS $T_HOST")
        onCreate(db)
    }

    // ---------- Host ----------
    fun insertHost(h: Host): Long {
        val cv = hostCv(h)
        return writableDatabase.insert(T_HOST, null, cv).also { h.id = it }
    }

    fun updateHost(h: Host): Int {
        return writableDatabase.update(T_HOST, hostCv(h), "id=?", arrayOf(h.id.toString()))
    }

    fun deleteHost(id: Long): Int {
        writableDatabase.delete(T_FORWARD, "hostId=?", arrayOf(id.toString()))
        return writableDatabase.delete(T_HOST, "id=?", arrayOf(id.toString()))
    }

    fun getHost(id: Long): Host? {
        val c = readableDatabase.query(T_HOST, null, "id=?", arrayOf(id.toString()), null, null, null)
        return c.use { if (it.moveToFirst()) cursorToHost(it) else null }
    }

    fun allHosts(): List<Host> {
        val out = ArrayList<Host>()
        val c = readableDatabase.query(T_HOST, null, null, null, null, null, "lastConnected DESC")
        c.use { while (it.moveToNext()) out.add(cursorToHost(it)) }
        return out
    }

    fun touchHost(id: Long) {
        val cv = ContentValues().apply { put("lastConnected", System.currentTimeMillis()) }
        writableDatabase.update(T_HOST, cv, "id=?", arrayOf(id.toString()))
    }

    private fun hostCv(h: Host) = ContentValues().apply {
        put("name", h.name)
        put("host", h.host)
        put("port", h.port)
        put("username", h.username)
        put("authType", h.authType)
        put("password", h.password)
        put("privateKey", h.privateKey)
        put("passphrase", h.passphrase)
        put("lastConnected", h.lastConnected)
        put("colorIndex", h.colorIndex)
        put("createdAt", h.createdAt)
    }

    private fun cursorToHost(c: android.database.Cursor) = Host(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        host = c.getString(c.getColumnIndexOrThrow("host")),
        port = c.getInt(c.getColumnIndexOrThrow("port")),
        username = c.getString(c.getColumnIndexOrThrow("username")),
        authType = c.getInt(c.getColumnIndexOrThrow("authType")),
        password = c.getString(c.getColumnIndexOrThrow("password")),
        privateKey = c.getString(c.getColumnIndexOrThrow("privateKey")),
        passphrase = c.getString(c.getColumnIndexOrThrow("passphrase")),
        lastConnected = c.getLong(c.getColumnIndexOrThrow("lastConnected")),
        colorIndex = c.getInt(c.getColumnIndexOrThrow("colorIndex")),
        createdAt = c.getLong(c.getColumnIndexOrThrow("createdAt"))
    )

    // ---------- Forward ----------
    fun insertForward(f: Forward): Long {
        val cv = forwardCv(f)
        return writableDatabase.insert(T_FORWARD, null, cv).also { f.id = it }
    }

    fun updateForward(f: Forward): Int =
        writableDatabase.update(T_FORWARD, forwardCv(f), "id=?", arrayOf(f.id.toString()))

    fun deleteForward(id: Long): Int =
        writableDatabase.delete(T_FORWARD, "id=?", arrayOf(id.toString()))

    fun forwardsForHost(hostId: Long): List<Forward> {
        val out = ArrayList<Forward>()
        val c = readableDatabase.query(T_FORWARD, null, "hostId=?", arrayOf(hostId.toString()), null, null, "createdAt ASC")
        c.use { while (it.moveToNext()) out.add(cursorToForward(it)) }
        return out
    }

    fun allForwards(): List<Forward> {
        val out = ArrayList<Forward>()
        val c = readableDatabase.query(T_FORWARD, null, null, null, null, null, "createdAt ASC")
        c.use { while (it.moveToNext()) out.add(cursorToForward(it)) }
        return out
    }

    private fun forwardCv(f: Forward) = ContentValues().apply {
        put("hostId", f.hostId)
        put("name", f.name)
        put("type", f.type)
        put("localHost", f.localHost)
        put("localPort", f.localPort)
        put("remoteHost", f.remoteHost)
        put("remotePort", f.remotePort)
        put("createdAt", f.createdAt)
    }

    private fun cursorToForward(c: android.database.Cursor) = Forward(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        hostId = c.getLong(c.getColumnIndexOrThrow("hostId")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        type = c.getInt(c.getColumnIndexOrThrow("type")),
        localHost = c.getString(c.getColumnIndexOrThrow("localHost")),
        localPort = c.getInt(c.getColumnIndexOrThrow("localPort")),
        remoteHost = c.getString(c.getColumnIndexOrThrow("remoteHost")),
        remotePort = c.getInt(c.getColumnIndexOrThrow("remotePort")),
        createdAt = c.getLong(c.getColumnIndexOrThrow("createdAt"))
    )
}
