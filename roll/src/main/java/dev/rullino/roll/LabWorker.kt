package dev.rullino.roll

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** End of the lab wait (F-005), also with the app closed: develops the roll and notifies. */
class LabWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val rollId = inputData.getLong(KEY_ROLL, -1L)
        if (rollId < 0) return Result.failure()
        return try {
            RollRepository.get(applicationContext).completeLab(rollId)?.let { LabNotifier.ready(applicationContext, rollId, it) }
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_ROLL = "roll"
    }
}

/** "Roll developed" notification (F-005, F-006). */
object LabNotifier {
    private const val CHANNEL = "lab"

    fun ready(context: Context, rollId: Long, photos: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Sviluppo del rullino", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, rollId.toInt(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Il rullino è sviluppato")
            .setContentText(if (photos == 1) "1 foto in galleria" else "$photos foto in galleria")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(rollId.toInt(), notification) }
    }
}
