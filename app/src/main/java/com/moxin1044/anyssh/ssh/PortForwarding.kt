package com.moxin1044.anyssh.ssh

import net.schmizz.sshj.SSHClient
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

/** 端口转发句柄 */
interface ForwardHandle {
    val name: String
    val type: String // "Local" / "Dynamic" / "Remote"
    val listenAddr: String
    val listenPort: Int
    val remote: String
    val active: Boolean
    val connections: Long
    fun stop()
}

/** 双向流管道 */
internal class Pipe(val from: InputStream, val to: OutputStream, val onClose: () -> Unit) : Runnable {
    override fun run() {
        val buf = ByteArray(8192)
        try {
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                to.flush()
            }
        } catch (_: Throwable) {
        } finally {
            try { to.close() } catch (_: Throwable) {}
            onClose()
        }
    }
}

/** 本地端口转发 (-L)：监听本地端口，把连接隧道到远端 host:port */
class LocalForwarder(
    override val name: String,
    private val ssh: SSHClient,
    private val localHost: String,
    override val listenPort: Int,
    private val remoteHost: String,
    private val remotePort: Int
) : ForwardHandle {

    override val type = "Local"
    override val listenAddr = localHost
    override val remote = "$remoteHost:$remotePort"
    @Volatile override var active: Boolean = false
        private set
    override val connections: Long
        get() = connCount.get()

    private val connCount = AtomicLong(0)
    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null
    @Volatile private var running = false

    fun start(): ForwardHandle {
        server = ServerSocket(listenPort, 50, java.net.InetAddress.getByName(localHost))
        running = true
        active = true
        acceptThread = Thread({
            while (running) {
                val s = try { server?.accept() } catch (_: Throwable) { null } ?: continue
                handle(s)
            }
        }, "local-fw-$listenPort").apply { isDaemon = true; start() }
        return this
    }

    private fun handle(client: Socket) {
        try {
            val remote = ssh.newDirectConnection(remoteHost, remotePort)
            connCount.incrementAndGet()
            val rin = remote.inputStream
            val rout = remote.outputStream
            val cin = client.getInputStream()
            val cout = client.getOutputStream()
            val t1 = Thread(Pipe(rin, cout) { closeAll(client, remote) }, "fw-r2l").apply { isDaemon = true }
            val t2 = Thread(Pipe(cin, rout) { closeAll(client, remote) }, "fw-l2r").apply { isDaemon = true }
            t1.start(); t2.start()
        } catch (_: Throwable) {
            try { client.close() } catch (_: Throwable) {}
        }
    }

    private fun closeAll(vararg closeables: AutoCloseable) {
        closeables.forEach { try { it.close() } catch (_: Throwable) {} }
    }

    override fun stop() {
        running = false
        active = false
        try { server?.close() } catch (_: Throwable) {}
    }
}

/** 动态 SOCKS5 端口转发 (-D) */
class SocksForwarder(
    override val name: String,
    private val ssh: SSHClient,
    private val localHost: String,
    override val listenPort: Int
) : ForwardHandle {

    override val type = "Dynamic"
    override val listenAddr = localHost
    override val remote = "SOCKS5"
    @Volatile override var active: Boolean = false
        private set
    override val connections: Long
        get() = connCount.get()
    private val connCount = AtomicLong(0)
    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null
    @Volatile private var running = false

    fun start(): ForwardHandle {
        server = ServerSocket(listenPort, 50, java.net.InetAddress.getByName(localHost))
        running = true
        active = true
        acceptThread = Thread({
            while (running) {
                val s = try { server?.accept() } catch (_: Throwable) { null } ?: continue
                handle(s)
            }
        }, "socks-fw-$listenPort").apply { isDaemon = true; start() }
        return this
    }

    private fun handle(client: Socket) {
        try {
            val ins = client.getInputStream()
            val outs = client.getOutputStream()
            // SOCKS5 握手：版本 + 方法数 + 方法
            val ver = ins.read()
            if (ver != 5) { client.close(); return }
            val nmethods = ins.read()
            val methods = ByteArray(nmethods).also { readFully(ins, it) }
            outs.write(byteArrayOf(0x05, 0x00)); outs.flush() // 无需认证

            // 请求：VER CMD RSV ATYP DST.ADDR DST.PORT
            if (ins.read() != 5) { client.close(); return }
            val cmd = ins.read()
            ins.read() // RSV
            val atyp = ins.read()
            val dstHost: String = when (atyp) {
                1 -> {
                    val b = ByteArray(4); readFully(ins, b)
                    b.joinToString(".") { (it.toInt() and 0xff).toString() }
                }
                3 -> {
                    val len = ins.read(); val b = ByteArray(len); readFully(ins, b); String(b)
                }
                4 -> {
                    val b = ByteArray(16); readFully(ins, b)
                    b.joinToString(":") { "%02x".format(it) }
                }
                else -> { client.close(); return }
            }
            val port = (ins.read() shl 8) or ins.read()
            if (cmd != 1) { // 仅支持 CONNECT
                outs.write(byteArrayOf(0x05, 0x07, 0, 1, 0, 0, 0, 0, 0, 0)); outs.flush(); client.close(); return
            }

            val remote = try { ssh.newDirectConnection(dstHost, port) } catch (_: Throwable) { null }
            if (remote == null) {
                outs.write(byteArrayOf(0x05, 0x05, 0, 1, 0, 0, 0, 0, 0, 0)); outs.flush(); client.close(); return
            }
            // 成功
            outs.write(byteArrayOf(0x05, 0x00, 0, 1, 0, 0, 0, 0, 0, 0)); outs.flush()
            connCount.incrementAndGet()
            val rin = remote.inputStream
            val rout = remote.outputStream
            Thread(Pipe(rin, outs) { closeAll(client, remote) }).apply { isDaemon = true }.start()
            Thread(Pipe(ins, rout) { closeAll(client, remote) }).apply { isDaemon = true }.start()
        } catch (_: Throwable) {
            try { client.close() } catch (_: Throwable) {}
        }
    }

    private fun readFully(ins: InputStream, b: ByteArray) {
        var off = 0
        while (off < b.size) {
            val n = ins.read(b, off, b.size - off)
            if (n < 0) throw java.io.EOFException()
            off += n
        }
    }

    private fun closeAll(vararg closeables: AutoCloseable) {
        closeables.forEach { try { it.close() } catch (_: Throwable) {} }
    }

    override fun stop() {
        running = false
        active = false
        try { server?.close() } catch (_: Throwable) {}
    }
}
