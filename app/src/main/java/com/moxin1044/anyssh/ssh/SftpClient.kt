package com.moxin1044.anyssh.ssh

import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.RemoteResourceInfo
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.xfer.FileSystemFile
import java.io.File
import java.io.FileOutputStream

/**
 * SFTP 文件浏览器：列目录、上传、下载、创建目录、删除。
 */
class SftpClient(private val ssh: SSHClient) {

    private val sftp: SFTPClient = ssh.newSFTPClient()

    val home: String
        get() = "/"

    fun list(path: String): List<RemoteResourceInfo> {
        return try {
            sftp.ls(path).sortedWith(compareByDescending<RemoteResourceInfo> { it.isDirectory }.thenBy { it.name })
        } catch (e: Throwable) {
            emptyList()
        }
    }

    fun mkdir(path: String): Boolean = try { sftp.mkdir(path); true } catch (_: Throwable) { false }

    fun rm(path: String): Boolean = try { sftp.rm(path); true } catch (_: Throwable) { false }

    fun rmdir(path: String): Boolean = try { sftp.rmdir(path); true } catch (_: Throwable) { false }

    /** 下载远端文件到本地 */
    fun download(remotePath: String, localFile: File): Boolean {
        return try {
            sftp.get(remotePath, FileSystemFile(localFile))
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** 上传本地文件到远端目录 */
    fun upload(localFile: File, remoteDir: String): Boolean {
        return try {
            val remotePath = if (remoteDir.endsWith("/")) "$remoteDir${localFile.name}" else "$remoteDir/${localFile.name}"
            sftp.put(FileSystemFile(localFile), remotePath)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** 重命名 */
    fun rename(oldPath: String, newPath: String): Boolean = try { sftp.rename(oldPath, newPath); true } catch (_: Throwable) { false }

    fun close() {
        try { sftp.close() } catch (_: Throwable) {}
    }
}
