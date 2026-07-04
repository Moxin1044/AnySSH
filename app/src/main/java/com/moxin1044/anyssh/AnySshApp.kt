package com.moxin1044.anyssh

import android.app.Application
import com.moxin1044.anyssh.data.DbHelper
import com.moxin1044.anyssh.ssh.SshManager
import net.schmizz.sshj.common.SecurityUtils
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

/**
 * 应用入口：注册 BouncyCastle、初始化数据库与 SSH 管理器。
 *
 * 关于 X25519 问题：
 * - Android 系统自带一个名为 "BC" 的旧 BouncyCastle 残留 provider，缺 X25519 KeyAgreement。
 * - sshj 默认使用名为 "BC" 的 provider 做 KEX，导致 "no such algorithm: X25519 for provider BC"。
 * - 修复：先移除系统残留 BC，再追加全新的 bcprov-jdk18on；并让 sshj 使用默认 JCA
 *   （Android 的 Conscrypt 原生支持 X25519）。BC 类仍可用于 OpenSSH 私钥解析。
 */
class AnySshApp : Application() {

    lateinit var dbHelper: DbHelper
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // 1. 移除 Android 系统残留的 "BC" provider（缺 X25519 等算法）
        Security.removeProvider("BC")
        // 2. 追加全新的 BouncyCastle（仅追加，不抢占位置）
        try {
            Security.addProvider(BouncyCastleProvider())
        } catch (e: Throwable) {
            // 忽略重复注册
        }
        // 3. 让 sshj 使用默认 JCA 链路做密钥交换（Conscrypt 原生支持 X25519），
        //    BC 仍可通过类路径加载，用于 OpenSSH 私钥解析。
        SecurityUtils.setSecurityProvider(null)
        dbHelper = DbHelper(this)
        SshManager.init(this)
    }

    companion object {
        @Volatile
        private var instance: AnySshApp? = null
        fun get(): AnySshApp = instance!!
    }
}
