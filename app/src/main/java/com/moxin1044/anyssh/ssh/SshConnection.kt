package com.moxin1044.anyssh.ssh

import android.content.Context
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.data.Host
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.transport.verification.PromiscuousVerifier
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.keyprovider.KeyProvider
import net.schmizz.sshj.userauth.method.AuthKeyboardInteractive
import net.schmizz.sshj.userauth.method.AuthPassword
import net.schmizz.sshj.userauth.method.AuthPublickey
import net.schmizz.sshj.userauth.method.PasswordResponseProvider
import net.schmizz.sshj.userauth.password.PasswordUtils

/**
 * 单条 SSH 连接封装：负责连接、认证、提供 Shell / SFTP / 端口转发能力。
 */
class SshConnection(val host: Host) {

    val client: SSHClient = SSHClient()

    @Volatile
    var connected: Boolean = false
        private set

    /** 已启动的端口转发（运行时句柄） */
    private val forwards = mutableListOf<ForwardHandle>()

    suspend fun connect(): Unit = withContext(Dispatchers.IO) {
        // 信任所有主机密钥（实际项目应使用 KnownHostsVerifier）
        client.addHostKeyVerifier(PromiscuousVerifier())
        client.setConnectTimeout(15000)
        client.setTimeout(30000)
        client.connect(host.host, host.port)

        when (host.authType) {
            0 -> {
                // sshj 的 authPassword(username, String) 在某些版本只尝试 "password" 方法，
                // 而很多服务器只允许 "keyboard-interactive"。这里显式同时提交两种方法，
                // sshj 会按服务器允许的顺序逐一尝试，显著提升兼容性。
                val pwd = host.password ?: ""
                val finder = PasswordUtils.createOneOff(pwd.toCharArray())
                try {
                    client.auth(
                        host.username,
                        AuthPassword(finder),
                        AuthKeyboardInteractive(PasswordResponseProvider(finder))
                    )
                } catch (e: UserAuthException) {
                    throw java.io.IOException(
                        "认证失败：${e.message}。请检查用户名/密码，并确认服务器允许 password 或 keyboard-interactive。",
                        e
                    )
                }
            }
            1 -> {
                val finder = PasswordUtils.createOneOff(host.passphrase?.toCharArray() ?: CharArray(0))
                val kp: KeyProvider = client.loadKeys(host.privateKey, null, finder)
                try {
                    client.auth(host.username, AuthPublickey(kp))
                } catch (e: UserAuthException) {
                    throw java.io.IOException(
                        "公钥认证失败：${e.message}。请检查私钥格式与口令。",
                        e
                    )
                }
            }
        }
        connected = true
    }

    fun ensureConnected() {
        if (!connected || !client.isConnected) {
            throw IllegalStateException("SSH 未连接")
        }
    }

    /** 启动交互式 Shell 会话 */
    fun startShell(): ShellSession {
        ensureConnected()
        val session = client.startSession()
        return ShellSession(host, client, session)
    }

    /** 启动 SFTP 客户端 */
    fun startSftp(): SftpClient {
        ensureConnected()
        return SftpClient(client)
    }

    /** 启动本地端口转发 (-L) */
    fun startLocalForward(name: String, localHost: String, localPort: Int, remoteHost: String, remotePort: Int): ForwardHandle {
        ensureConnected()
        val handle = LocalForwarder(name, client, localHost, localPort, remoteHost, remotePort).start()
        forwards.add(handle)
        return handle
    }

    /** 启动动态 SOCKS5 转发 (-D) */
    fun startDynamicForward(name: String, localHost: String, localPort: Int): ForwardHandle {
        ensureConnected()
        val handle = SocksForwarder(name, client, localHost, localPort).start()
        forwards.add(handle)
        return handle
    }

    /** 停止某个转发 */
    fun stopForward(handle: ForwardHandle) {
        handle.stop()
        forwards.remove(handle)
    }

    fun allForwards(): List<ForwardHandle> = forwards.toList()

    fun disconnect() {
        forwards.toList().forEach { it.stop() }
        forwards.clear()
        try { client.disconnect() } catch (_: Throwable) {}
        connected = false
    }

    companion object {
        /** 建立/复用某个主机的连接（每次调用都新建一条，调用方负责管理） */
        suspend fun open(host: Host): SshConnection = withContext(Dispatchers.IO) {
            val conn = SshConnection(host)
            conn.connect()
            AnySshApp.get().dbHelper.touchHost(host.id)
            conn
        }
    }
}
