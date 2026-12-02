package com.personal.ordenacapturas

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.MediaStore

class ScreenshotJobService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val appCtx = applicationContext
        Thread {
            try {
                MoverEngine.movePending(appCtx, forceImmediate = false)
            } finally {
                schedule(appCtx)
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        schedule(applicationContext)
        return false
    }

    companion object {
        private const val JOB_ID = 4109

        fun isScheduled(context: Context): Boolean {
            val js = context.getSystemService(JobScheduler::class.java) ?: return false
            return js.getPendingJob(JOB_ID) != null
        }

        fun schedule(context: Context) {
            val prefs = MoverPrefs(context)
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (!prefs.autoEnabled || !MoverEngine.hasStoragePermission(context)) {
                js.cancel(JOB_ID)
                return
            }

            val builder = JobInfo.Builder(JOB_ID, ComponentName(context, ScreenshotJobService::class.java))
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                    )
                )
                .setTriggerContentUpdateDelay(4_000L)
                .setTriggerContentMaxDelay(12_000L)

            if (prefs.moveRecordings) {
                builder.addTriggerContentUri(
                    JobInfo.TriggerContentUri(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                    )
                )
            }

            js.schedule(builder.build())
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            ScreenshotJobService.schedule(context.applicationContext)
        }
    }
}
