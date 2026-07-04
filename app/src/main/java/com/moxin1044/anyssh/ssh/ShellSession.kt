package com.moxin1044.anyssh.ssh

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.moxin1044.anyssh.data.Host
import com.moxin1044.anyssh.terminal.AnsiParser
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Message
import net.schmizz.sshj.common.SSHPacket
import net.schmizz.sshj.connection.channel.direct.PTYMode
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.transport.Transport
import java.io.InputStream
import java.lang.reflect.Field
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shell 会话：将 sshj 的 Shell 流桥接到 [AnsiParser] 终端模拟器。
 *
 * 写入：绕过 sshj 的 ChannelOutputStream（在 Android 上有 wpos 变负数的 bug），
 * 直接用反射拿到 Transport，构造 CHANNEL_DATA 包发送。
 */
class ShellSession(
    val host: Host,
    val client: SSHClient,
    val session: Session
) {
    private var shell: Session.Shell? = null
    private var input: InputStream? = null

    private val readerThread = Thread(this::readerLoop, "ssh-reader-${host.id}")
    private val running = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 写线程：所有写入串行化 */
    private val writeExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ssh-writer-${host.id}").apply { isDaemon = true }
    }

    /** 反射拿到的 AbstractChannel.trans 字段 */
    private var transField: Field? = null
    private var transport: Transport? = null

    var terminal: AnsiParser? = null
    var onClose: (() -> Unit)? = null
    var onData: (() -> Unit)? = null

    @Volatile
    var lastError: String? = null
        private set

    fun start(rows: Int, cols: Int) {
        val modes = mapOf(
            PTYMode.ECHO to 1,
            PTYMode.ICANON to 1,
            PTYMode.ISIG to 1,
            PTYMode.ICRNL to 1,
            PTYMode.OPOST to 1,
            PTYMode.ONLCR to 1
        )
        session.allocatePTY("xterm-256color", cols, rows, 0, 0, modes)
        shell = session.startShell()
        input = shell!!.inputStream

        // 反射获取 Transport，用于直接发送 CHANNEL_DATA
        try {
            // AbstractChannel 类层次：Session.Shell -> Session -> AbstractChannel
            var cls: Class<*>? = shell!!.javaClass
            var field: Field? = null
            while (cls != null) {
                try {
                    field = cls.getDeclaredField("trans")
                    break
                } catch (_: NoSuchFieldException) {
                    cls = cls.superclass
                }
            }
            field?.isAccessible = true
            transField = field
            transport = field?.get(shell) as? Transport
        } catch (e: Throwable) {
            Log.e("ShellSession", "反射获取 trans 失败: ${e.message}")
        }

        running.set(true)
        readerThread.isDaemon = true
        readerThread.start()
        Log.i("ShellSession", "shell 已启动 PTY=${rows}x${cols} open=${shell!!.isOpen} recipient=${shell!!.recipient} maxPacket=${shell!!.remoteMaxPacketSize} winSize=${shell!!.remoteWinSize} trans=${transport != null}")
    }

    fun isRunning(): Boolean = running.get() && readerThread.isAlive

    private fun readerLoop() {
        val buf = ByteArray(8192)
        val ins = input ?: run {
            lastError = "shell 输入流为空"
            running.set(false)
            mainHandler.post { onClose?.invoke() }
            return
        }
        Log.i("ShellSession", "reader 线程启动，开始读取服务器数据")
        try {
            while (running.get()) {
                val n = ins.read(buf)
                if (n < 0) {
                    Log.i("ShellSession", "reader: EOF (n=$n)")
                    break
                }
                if (n == 0) continue
                val data = buf.copyOf(n)
                Log.d("ShellSession", "reader 收到 $n bytes: ${data.joinToString(",") { (it.toInt() and 0xff).toString() }}")
                val parser = terminal
                if (parser != null) {
                    parser.feed(String(data, Charsets.UTF_8))
                    mainHandler.post { onData?.invoke() }
                }
            }
        } catch (e: Throwable) {
            lastError = e.message
            Log.w("ShellSession", "reader 异常: ${e.javaClass.simpleName}: ${e.message}")
        } finally {
            running.set(false)
            mainHandler.post { onClose?.invoke() }
        }
    }

    /** 发送用户输入到 shell（直接构造 CHANNEL_DATA 包，绕过 ChannelOutputStream） */
    fun send(bytes: ByteArray) {
        val sh = shell ?: run {
            Log.w("ShellSession", "send: shell 为 null")
            return
        }
        val trans = transport ?: run {
            Log.w("ShellSession", "send: transport 为 null")
            return
        }
        writeExecutor.execute {
            try {
                if (!sh.isOpen) {
                    Log.w("ShellSession", "send: channel 未 open")
                    return@execute
                }
                val recipient = sh.recipient
                val maxPacket = sh.remoteMaxPacketSize
                val winSize = sh.remoteWinSize
                if (winSize <= 0) {
                    Log.w("ShellSession", "send: window 为 0，等待扩展")
                    return@execute
                }
                // 分片发送，每片不超过 maxPacket 和 winSize
                var off = 0
                while (off < bytes.size) {
                    val len = Math.min(bytes.size - off, Math.min(maxPacket, winSize.toInt().coerceAtLeast(1)))
                    // SSHPacket(Message) 在 0.39.0 可能不预留 5 字节 header，
                    // 而 Encoder.encode 需要 buffer.rpos() >= 5（startOfPacket = rpos - 5），
                    // 手动预留 header 空间避免越界
                    val packet = SSHPacket(5 + 1 + 4 + 4 + len)
                    packet.wpos(5)
                    packet.putMessageID(Message.CHANNEL_DATA)
                    packet.putUInt32(recipient.toLong() and 0xFFFFFFFFL)
                    packet.putUInt32(len.toLong())
                    packet.putRawBytes(bytes, off, len)
                    packet.rpos(5)
                    val arr = packet.array()
                    val hex = (0 until packet.wpos()).joinToString(" ") { "%02x".format(arr[it].toInt() and 0xff) }
                    Log.d("ShellSession", "packet rpos=${packet.rpos()} wpos=${packet.wpos()} hex=$hex")
                    trans.write(packet)
                    off += len
                }
                Log.d("ShellSession", "send ${bytes.size} bytes 完成")
            } catch (e: Throwable) {
                Log.w("ShellSession", "send 失败: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    fun resize(rows: Int, cols: Int) {
        send("stty rows $rows cols $cols\n".toByteArray())
    }

    fun close() {
        running.set(false)
        try { shell?.close() } catch (_: Throwable) {}
        try { session.close() } catch (_: Throwable) {}
        writeExecutor.shutdown()
    }
}
