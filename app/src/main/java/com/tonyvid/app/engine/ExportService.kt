package com.tonyvid.app.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.util.UnstableApi
import com.tonyvid.app.R
import com.tonyvid.app.data.ProjectStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The one export that can run at a time, shared between the service and the editor. */
object ExportManager {
    sealed interface State {
        data object Idle : State
        data class Running(val projectId: String, val progress: Int) : State
        data class Done(val projectId: String, val uri: Uri) : State
        data class Failed(val projectId: String, val message: String) : State
    }

    internal val mutableState = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutableState.asStateFlow()

    val isRunning: Boolean get() = state.value is State.Running

    fun start(context: Context, projectId: String) {
        if (isRunning) return
        mutableState.value = State.Running(projectId, 0)
        context.startForegroundService(Intent(context, ExportService::class.java).putExtra(ExportService.EXTRA_PROJECT_ID, projectId))
    }

    fun cancel(context: Context) {
        if (!isRunning) return
        context.startService(Intent(context, ExportService::class.java).setAction(ExportService.ACTION_CANCEL))
    }

    /** Clears a finished or failed result once the user has seen it. */
    fun acknowledge() {
        if (!isRunning) mutableState.value = State.Idle
    }
}

/**
 * Runs an export in the foreground so it keeps going when the app is in the background or the
 * screen is off, with progress in a notification.
 */
@UnstableApi
class ExportService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var lastNotifiedProgress = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            job?.cancel()
            ExportManager.mutableState.value = ExportManager.State.Idle
            stopSelf()
            return START_NOT_STICKY
        }
        val projectId = intent?.getStringExtra(EXTRA_PROJECT_ID)
        if (projectId == null || job?.isActive == true) return START_NOT_STICKY

        createChannel()
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        ServiceCompat.startForeground(this, NOTIFICATION_ID, progressNotification(0), type)

        job = scope.launch {
            val state = try {
                val project = ProjectStore(filesDir).load(projectId) ?: throw IllegalStateException("The project could not be found.")
                val uri = VideoExporter(this@ExportService).export(project, project.exportSettings) { progress ->
                    ExportManager.mutableState.value = ExportManager.State.Running(projectId, progress)
                    updateProgress(progress)
                }
                showDone(uri)
                ExportManager.State.Done(projectId, uri)
            } catch (e: CancellationException) {
                ExportManager.State.Idle
            } catch (e: Exception) {
                val settings = runCatching { ProjectStore(filesDir).load(projectId)?.exportSettings }.getOrNull() ?: com.tonyvid.core.model.ExportSettings()
                val message = (e as? androidx.media3.transformer.ExportException)?.let { ExportErrors.describe(it.errorCode, settings) }
                    ?: e.message ?: "The export stopped unexpectedly. Try again."
                showFailed(message)
                ExportManager.State.Failed(projectId, message)
            }
            ExportManager.mutableState.value = state
            ServiceCompat.stopForeground(this@ExportService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun updateProgress(progress: Int) {
        if (progress == lastNotifiedProgress) return
        lastNotifiedProgress = progress
        notificationManager.notify(NOTIFICATION_ID, progressNotification(progress))
    }

    private val notificationManager get() = getSystemService(NotificationManager::class.java)

    private fun createChannel() {
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Exports", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress and results of video exports"
            },
        )
    }

    private fun progressNotification(progress: Int): Notification {
        val cancel = PendingIntent.getService(
            this, 0, Intent(this, ExportService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Exporting video")
            .setContentText("$progress%")
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Cancel", cancel)
            .build()
    }

    private fun showDone(uri: Uri) {
        val open = PendingIntent.getActivity(
            this, 1,
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            PendingIntent.FLAG_IMMUTABLE,
        )
        notificationManager.notify(
            RESULT_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Video saved to Gallery")
                .setContentText("Tap to play")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun showFailed(message: String) {
        notificationManager.notify(
            RESULT_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Export failed")
                .setContentText(message)
                .setAutoCancel(true)
                .build(),
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PROJECT_ID = "projectId"
        const val ACTION_CANCEL = "com.tonyvid.app.CANCEL_EXPORT"
        private const val CHANNEL_ID = "exports"
        private const val NOTIFICATION_ID = 1
        private const val RESULT_NOTIFICATION_ID = 2
    }
}
