package app.subprism

import android.app.Application
import android.content.Context
import app.subprism.data.LinkServer
import app.subprism.data.Repository

class App : Application() {
    // 懒加载：系统可能只为 ConfigProvider 拉起进程，且调用会早于 onCreate
    val repository by lazy { Repository(this) }
    val linkServer by lazy { LinkServer(repository) }
}

val Context.repository: Repository get() = (applicationContext as App).repository
