package com.ahmed.voicerec

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.TimeUnit

object UploadState {
    val pendingCount = MutableStateFlow(0)
    val lastStatus = MutableStateFlow<String?>(null)
}

/** يرفع ملفًا مكتملًا إلى تلجرام مع منع التكرار وإعادة المحاولة التلقائية عند توفر الشبكة */
class UploadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    companion object {
        private const val PREF_NAME = "pending"
        private const val KEY_PENDING_PREFIX = "pending_dests_"
        private const val KEY_DONE_PREFIX = "done_dests_"
        private val lock = Any()

        private fun enabledDestinations(prefs: Prefs): List<String> = buildList {
            if (prefs.telegramEnabled && prefs.telegramToken.isNotBlank()) add("telegram")
        }

        /** يحسب عدد الملفات المعلقة الفعلي بعد استبعاد أي ملفات محذوفة أو غير موجودة */
        fun refreshPendingCount(ctx: Context): Int = synchronized(lock) {
            val appCtx = ctx.applicationContext
            val sp = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val recDir = RecorderService.dir(appCtx)
            val editor = sp.edit()
            var count = 0
            var modified = false

            for ((key, value) in sp.all) {
                if (key.startsWith(KEY_PENDING_PREFIX)) {
                    val fileName = key.removePrefix(KEY_PENDING_PREFIX)
                    val f = File(recDir, fileName)
                    val dests = (value as? String)?.split(",")?.filter { it.isNotBlank() }.orEmpty()
                    if (!f.exists() || dests.isEmpty()) {
                        editor.remove(key)
                        editor.remove(fileName)
                        modified = true
                    } else {
                        count++
                    }
                }
            }
            if (modified) editor.apply()
            UploadState.pendingCount.value = count
            count
        }

        fun isFileUploaded(ctx: Context, fileName: String): Boolean {
            val sp = ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val done = sp.getString("$KEY_DONE_PREFIX$fileName", "").orEmpty()
            return done.split(",").contains("telegram")
        }

        fun isFilePending(ctx: Context, fileName: String): Boolean {
            val sp = ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val pending = sp.getString("$KEY_PENDING_PREFIX$fileName", "").orEmpty()
            return pending.isNotBlank()
        }

        fun onFileDeleted(ctx: Context, fileName: String) = synchronized(lock) {
            val sp = ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            sp.edit()
                .remove("$KEY_PENDING_PREFIX$fileName")
                .remove("$KEY_DONE_PREFIX$fileName")
                .remove(fileName)
                .apply()
            val wm = WorkManager.getInstance(ctx.applicationContext)
            wm.cancelUniqueWork("upload_${fileName}_telegram")
            refreshPendingCount(ctx)
        }

        fun enqueue(ctx: Context, path: String, force: Boolean) {
            val appCtx = ctx.applicationContext
            val file = File(path)
            if (!file.exists() || !file.isFile || file.name.endsWith(".part") || file.length() <= 0L) {
                refreshPendingCount(appCtx)
                return
            }
            if (file.absolutePath == RecorderService.activePartPath) {
                return
            }

            val prefs = Prefs(appCtx)
            if (!force && !prefs.autoUpload) return
            val allDests = enabledDestinations(prefs)
            if (allDests.isEmpty()) return

            val sp = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val destsToRun: List<String>
            synchronized(lock) {
                val alreadyDone = sp.getString("$KEY_DONE_PREFIX${file.name}", "")
                    ?.split(",")
                    ?.filter { it.isNotBlank() }
                    ?.toSet()
                    .orEmpty()

                destsToRun = if (force) {
                    allDests.filter { it !in alreadyDone }.ifEmpty { allDests }
                } else {
                    allDests.filter { it !in alreadyDone }
                }

                if (destsToRun.isEmpty()) {
                    refreshPendingCount(appCtx)
                    return
                }

                val existingPending = sp.getString("$KEY_PENDING_PREFIX${file.name}", "")
                    ?.split(",")
                    ?.filter { it.isNotBlank() }
                    ?.toSet()
                    .orEmpty()
                val mergedPending = (existingPending + destsToRun).distinct()

                sp.edit()
                    .putString("$KEY_PENDING_PREFIX${file.name}", mergedPending.joinToString(","))
                    .putInt(file.name, mergedPending.size)
                    .apply()
                refreshPendingCount(appCtx)
            }

            val net = if (prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val wm = WorkManager.getInstance(appCtx)
            val policy = if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP

            destsToRun.forEach { d ->
                val req = OneTimeWorkRequestBuilder<UploadWorker>()
                    .setInputData(workDataOf("path" to file.absolutePath, "dest" to d))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
                    .addTag("upload_all")
                    .addTag("file_${file.name}")
                    .build()
                wm.enqueueUniqueWork("upload_${file.name}_$d", policy, req)
            }
        }

        /** يعيد جدولة جميع الملفات المكتملة المعلقة */
        fun retryAllPending(ctx: Context) {
            val appCtx = ctx.applicationContext
            val prefs = Prefs(appCtx)
            val allDests = enabledDestinations(prefs)
            if (allDests.isEmpty()) return

            RecorderService.recoverOrphanedSegments(appCtx)
            val recDir = RecorderService.dir(appCtx)
            val mp3Files = recDir.listFiles { f ->
                f.isFile && f.extension.equals("mp3", ignoreCase = true) && !f.name.endsWith(".part") && f.length() > 0L
            } ?: emptyArray()

            val sp = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            for (f in mp3Files) {
                val done = sp.getString("$KEY_DONE_PREFIX${f.name}", "")
                    ?.split(",")
                    ?.filter { it.isNotBlank() }
                    ?.toSet()
                    .orEmpty()
                val pending = sp.getString("$KEY_PENDING_PREFIX${f.name}", "")
                    ?.split(",")
                    ?.filter { it.isNotBlank() }
                    ?.toSet()
                    .orEmpty()
                val needsUpload = pending.isNotEmpty() || (prefs.autoUpload && allDests.any { it !in done })
                if (needsUpload) {
                    enqueue(appCtx, f.absolutePath, force = true)
                }
            }
            refreshPendingCount(appCtx)
        }
    }

    override suspend fun doWork(): Result {
        val path = inputData.getString("path") ?: return Result.failure()
        val dest = inputData.getString("dest") ?: return Result.failure()
        val file = File(path)

        if (!file.exists()) {
            onFileDeleted(applicationContext, file.name)
            return Result.success()
        }

        if (file.name.endsWith(".part") || file.absolutePath == RecorderService.activePartPath || file.length() <= 0L) {
            return Result.retry()
        }

        val prefs = Prefs(applicationContext)
        return try {
            val ok = TelegramManager.uploadAudio(applicationContext, file)
            if (!ok) {
                if (prefs.telegramOwnerId.isBlank()) {
                    UploadState.lastStatus.value = "بانتظار المالك للضغط على /start في تيليجرام لرفع ${file.name}"
                }
                return Result.retry()
            }

            markDone(file, dest, prefs)
            UploadState.lastStatus.value = "تم إرسال ${file.name} لتلجرام بنجاح ✓"
            Result.success()
        } catch (e: Exception) {
            UploadState.lastStatus.value = "في انتظار الشبكة لإعادة محاولة رفع ${file.name}..."
            Result.retry()
        }
    }

    private fun markDone(file: File, dest: String, prefs: Prefs) {
        val sp = applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        var deletedLocal = false
        synchronized(lock) {
            val doneSet = sp.getString("$KEY_DONE_PREFIX${file.name}", "")
                ?.split(",")
                ?.filter { it.isNotBlank() }
                ?.toMutableSet() ?: mutableSetOf()
            doneSet.add(dest)

            val pendingList = sp.getString("$KEY_PENDING_PREFIX${file.name}", "")
                ?.split(",")
                ?.filter { it.isNotBlank() && it != dest && it !in doneSet }
                .orEmpty()

            val editor = sp.edit()
            editor.putString("$KEY_DONE_PREFIX${file.name}", doneSet.joinToString(","))

            if (pendingList.isEmpty()) {
                editor.remove("$KEY_PENDING_PREFIX${file.name}")
                editor.remove(file.name)
                if (prefs.deleteAfterUpload && file.exists()) {
                    deletedLocal = runCatching { file.delete() }.getOrDefault(false)
                    if (deletedLocal) {
                        editor.remove("$KEY_DONE_PREFIX${file.name}")
                    }
                }
            } else {
                editor.putString("$KEY_PENDING_PREFIX${file.name}", pendingList.joinToString(","))
                editor.putInt(file.name, pendingList.size)
            }
            editor.apply()
            refreshPendingCount(applicationContext)
        }
        RecorderState.notifyFilesChanged()
    }
}
