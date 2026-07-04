# AnySSH

Android 平台的 SSH 客户端工具，支持远程管理、交互式终端、SFTP 文件管理、端口转发与 SSH 隧道。界面遵循 Material Design 规范，简洁美观。

## 功能特性

- **主机管理**：添加、编辑、删除 SSH 主机配置，支持密码与私钥认证
- **交互式终端**：自研 ANSI 解析器 + Canvas 渲染，完整支持 16 色、光标控制、滚动历史
- **SFTP 文件管理**：浏览远端目录、上传/下载文件
- **端口转发**：本地端口转发（Local Forward）、远程端口转发（Remote Forward）
- **SSH 隧道**：动态端口转发（SOCKS 代理）
- **前台服务**：保持隧道长时间运行，防止系统回收

## 技术栈

| 分类 | 技术 |
|------|------|
| 语言 | Kotlin |
| 构建工具 | AGP 9.2.1 / Gradle 9 |
| 最低 SDK | 29（Android 10）|
| 目标 SDK | 36（Android 16）|
| SSH 库 | sshj 0.39.0 |
| 加密库 | BouncyCastle 1.78.1（bcprov-jdk18on）|
| 日志 | SLF4J Android 1.7.36 |
| UI | Material Components 1.12.0 / AndroidX |
| 异步 | Kotlin Coroutines 1.8.1 |
| 存储 | SQLite（自研 DbHelper）|

## 项目结构

```
app/src/main/java/com/moxin1044/anyssh/
├── AnySshApp.kt                  # Application 入口，SSH 配置初始化
├── data/
│   ├── Host.kt                   # 主机数据模型
│   └── DbHelper.kt               # SQLite 数据库
├── ssh/
│   ├── SshManager.kt             # SSH 连接池管理
│   ├── SshConnection.kt          # 单个 SSH 连接封装
│   ├── ShellSession.kt           # Shell 会话（PTY + I/O 桥接）
│   ├── SftpClient.kt             # SFTP 文件操作
│   └── PortForwarding.kt         # 端口转发管理
├── terminal/
│   ├── AnsiParser.kt             # ANSI 转义序列解析器
│   ├── TerminalBuffer.kt         # 终端缓冲区（字符 + 颜色）
│   └── TerminalView.kt           # 终端渲染视图（Canvas）
└── ui/
    ├── MainActivity.kt           # 主界面（底部导航）
    ├── common/HostColors.kt      # 主机标识色
    ├── hosts/                    # 主机列表 Fragment
    ├── tunnels/                  # 隧道列表 Fragment
    ├── settings/                 # 设置 Fragment
    ├── terminal/TerminalActivity.kt
    ├── sftp/SftpActivity.kt
    └── forward/ForwardActivity.kt
```

## 构建与运行

### 环境要求

- JDK 17+（推荐使用 Android Studio 内置 JBR）
- Android Studio（支持 AGP 9.2.1）

### 构建命令

```bash
# Windows PowerShell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:assembleDebug

# 输出 APK
# app/build/outputs/apk/debug/app-debug.apk
```

### 安装到设备

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 关键实现说明

### SSH 加密协商

Android 系统内置的 `BC` 安全 provider 缺少 X25519 KeyAgreement 算法，会导致密钥交换失败。解决方案：

1. 移除系统 stub `BC` provider
2. 引入 `bcprov-jdk18on` 用于 OpenSSH 私钥解析
3. 配置 sshj 使用 Android 默认 JCA（Conscrypt），原生支持 X25519

详见 [AnySshApp.kt](app/src/main/java/com/moxin1044/anyssh/AnySshApp.kt)。

### 终端 I/O 桥接

sshj 0.39.0 的 `ChannelOutputStream` 存在 `Encoder.encode()` 越界 bug（`startOfPacket = rpos - 5` 当 rpos < 5 时为负数）。解决方案：

- 通过反射获取 `AbstractChannel.trans` 字段（`Transport` 实例）
- 手动构造 `SSH_MSG_CHANNEL_DATA` 包，预留 5 字节 header 空间
- 使用单线程 Executor 串行化写入，避免并发问题

详见 [ShellSession.kt](app/src/main/java/com/moxin1044/anyssh/ssh/ShellSession.kt)。

### ANSI 解析器

自研轻量 ANSI 解析器，支持：

- CSI 序列：光标移动、清屏/清行、SGR 颜色、滚动区域
- OSC 序列：标题设置（以 BEL 或 ST 结束）
- 字符集切换、DECSC/DECRC、IND/RI/NEL
- 16 色调色板 + 加粗/暗淡/下划线

详见 [AnsiParser.kt](app/src/main/java/com/moxin1044/anyssh/terminal/AnsiParser.kt)。

## 权限说明

| 权限 | 用途 |
|------|------|
| `INTERNET` | SSH 网络连接 |
| `ACCESS_NETWORK_STATE` | 检测网络状态 |
| `WAKE_LOCK` | 保持 CPU 唤醒（隧道运行时）|
| `FOREGROUND_SERVICE` | 前台服务保活 |
| `FOREGROUND_SERVICE_DATA_SYNC` | 数据同步类型前台服务 |
| `POST_NOTIFICATIONS` | 前台服务通知（Android 13+）|

## 许可证

本项目仅供学习和个人使用。
