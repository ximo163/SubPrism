package app.subprism.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import app.subprism.App
import app.subprism.MainActivity
import app.subprism.R

/**
 * 让链接服务在切到 Clash 之后仍能应答：普通后台进程几秒内就会被系统冻结，必须是前台服务。
 * 从最近任务里划掉 SubPrism，服务随之停止，不会一直留在后台。
 */
class LinkService : Service() {
    private val app get() = application as App

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, notification())
        if (intent?.action == ACTION_STOP) {
            app.repository.update { it.copy(listen = false) }
            stopSelf()
        } else {
            app.repository.state.value.let { app.linkServer.start(it.port, it.lan) }
            if (app.linkServer.state.value is LinkServer.State.Failed) stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    /** 监听失败时保留失败状态，界面要据此提示换端口。 */
    override fun onDestroy() {
        if (app.linkServer.state.value is LinkServer.State.On) app.linkServer.stop()
    }

    override fun onBind(intent: Intent?) = null

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("link", "本地链接服务", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, LinkService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "link")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("本地链接可用")
            .setContentText("Clash 现在可以更新订阅")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "停止", stop).build())
            .build()
    }

    companion object {
        private const val ACTION_STOP = "stop"

        /** 按当前设置启动、换端口或停止。只在界面可见时调用。 */
        fun sync(context: Context, state: AppState) {
            val intent = Intent(context, LinkService::class.java)
            if (state.listen) context.startForegroundService(intent) else context.stopService(intent)
        }
    }
}
