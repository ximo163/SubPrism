package app.subprism.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.subprism.repository
import java.io.File
import java.io.FileNotFoundException

/**
 * Clash 点“更新”时来这里取配置：content://<包名>.config/<口令>。
 * 每次都现拉订阅、现套规则，因此不需要常驻后台，也不需要开本地端口。
 *
 * 必须对外导出：Clash 在后台自动更新时没有临时授权可用。安全性靠 256 位随机口令，
 * 与订阅链接本身的保护方式相同。
 */
class ConfigProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context!!
        val yaml = try {
            uri.lastPathSegment?.let { context.repository.serve(it) }
        } catch (e: Exception) {
            throw FileNotFoundException("SubPrism：${e.message}") // 只有这个异常能带着消息跨进程
        } ?: throw FileNotFoundException("SubPrism：这份订阅已被删除")

        val file = File.createTempFile("config", ".yaml", context.cacheDir)
        try {
            file.writeText(yaml)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            file.delete() // 已打开的描述符仍可读，节点信息不留在磁盘上
        }
    }

    override fun getType(uri: Uri) = "application/yaml"
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0

    companion object {
        fun uri(context: Context, sub: Subscription): Uri = Uri.parse("content://${context.packageName}.config/${sub.token}")
    }
}
