package com.moxin1044.anyssh.ssh

import android.content.Context
import com.moxin1044.anyssh.data.Host
import java.util.concurrent.ConcurrentHashMap

/**
 * SSH 连接与活跃隧道（端口转发）全局管理器。
 *
 * - [open]：建立到主机的连接，返回 [SshConnection]
 * - [get]：取已有连接
 * - [close]：关闭某主机的所有会话与转发
 * - [activeForwards]：列出所有活跃端口转发（跨主机）
 */
object SshManager {

    private lateinit var appContext: Context

    private val connections = ConcurrentHashMap<Long, SshConnection>() // hostId -> connection

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** 建立连接（如果已存在且仍存活则复用，否则重建） */
    suspend fun open(host: Host): SshConnection {
        val existing = connections[host.id]
        if (existing != null) {
            val alive = try { existing.connected && existing.client.isConnected } catch (_: Throwable) { false }
            if (alive) return existing
            // 死连接：清理后重建
            connections.remove(host.id)
            try { existing.disconnect() } catch (_: Throwable) {}
        }
        val conn = SshConnection.open(host)
        connections[host.id] = conn
        return conn
    }

    fun get(hostId: Long): SshConnection? = connections[hostId]

    fun close(hostId: Long) {
        connections.remove(hostId)?.disconnect()
    }

    fun closeAll() {
        connections.values.toList().forEach { it.disconnect() }
        connections.clear()
    }

    /** 列出所有活跃端口转发 */
    fun activeForwards(): List<Pair<SshConnection, ForwardHandle>> {
        val out = ArrayList<Pair<SshConnection, ForwardHandle>>()
        connections.values.forEach { conn ->
            conn.allForwards().forEach { out.add(conn to it) }
        }
        return out
    }
}
