package com.moxin1044.anyssh.data

/**
 * SSH 主机配置
 */
data class Host(
    var id: Long = 0,
    var name: String,
    var host: String,
    var port: Int = 22,
    var username: String,
    /** 0=密码, 1=私钥 */
    var authType: Int = 0,
    var password: String? = null,
    var privateKey: String? = null,
    var passphrase: String? = null,
    var lastConnected: Long = 0,
    var colorIndex: Int = 0,
    var createdAt: Long = System.currentTimeMillis()
)

/**
 * 端口转发规则
 */
data class Forward(
    var id: Long = 0,
    var hostId: Long,
    var name: String,
    /** 0=本地(-L), 1=远程(-R), 2=动态SOCKS(-D) */
    var type: Int = 0,
    var localHost: String = "127.0.0.1",
    var localPort: Int,
    var remoteHost: String = "127.0.0.1",
    var remotePort: Int = 0,
    var createdAt: Long = System.currentTimeMillis()
)
