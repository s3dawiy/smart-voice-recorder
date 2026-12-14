package com.ahmed.voicerec

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

/** حالة التسجيل المشتركة بين الخدمة والواجهة */
object RecorderState {
    val recording = MutableStateFlow(false)
    val silentPaused = MutableStateFlow(false)
    val recordedMs = MutableStateFlow(0L)
    val level = MutableStateFlow(0f)
    val segments = MutableStateFlow(0)
    val error = MutableStateFlow<String?>(null)

    // حالات إضافية للمكالمات والإشعارات وتحديث قائمة الملفات
    val inCall = MutableStateFlow(false)
    val callPaused = MutableStateFlow(false)
    val activeCallRecording = MutableStateFlow(false)
    val statusDetail = MutableStateFlow<String?>(null)
    val notificationsBlocked = MutableStateFlow(false)
    val filesVersion = MutableStateFlow(0)

    fun notifyFilesChanged() {
        filesVersion.value += 1
    }
}

fun ensureChannel(ctx: Context) {
    runCatching {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val recChannel = NotificationChannel(
            "recording",
            "التسجيل الصوتي",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "إشعار استمرار خدمة التسجيل الصوتي في الخلفية"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        val alertChannel = NotificationChannel(
            "alerts",
            "تنبيهات الرفع والحساب",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "تنبيهات حالة رفع التسجيلات وسحابة تلجرام"
        }
        nm.createNotificationChannel(recChannel)
        nm.createNotificationChannel(alertChannel)
    }
}

fun areAppNotificationsEnabled(ctx: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 33) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
    }
    if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
    val nm = ctx.getSystemService(NotificationManager::class.java) ?: return true
    val ch = nm.getNotificationChannel("recording")
    return ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE
}

class RecorderService : Service() {

    companion object {
        const val ACTION_STOP = "com.ahmed.voicerec.STOP"
        const val ACTION_REFRESH_NOTIF = "com.ahmed.voicerec.REFRESH_NOTIF"
        const val ACTION_RESUME_IF_DESIRED = "com.ahmed.voicerec.RESUME_IF_DESIRED"
        private const val NOTIF_ID = 1
        private val fileNamingLock = Any()

        @Volatile
        var activePartPath: String? = null
            private set

        fun dir(ctx: Context): File {
            val base = runCatching { ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) }.getOrNull()
                ?: ctx.filesDir
            val d = File(base, "Recordings")
            if (!d.exists()) d.mkdirs()
            return d
        }

        /** يولد اسم ملف فريد غير متعارض (ملف مؤقت .mp3.part وملف نهائي .mp3) */
        fun createUniqueSegmentFiles(outDir: File, prefix: String = "REC"): Pair<File, File> =
            synchronized(fileNamingLock) {
                if (!outDir.exists()) outDir.mkdirs()
                val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                val baseName = "${prefix}_${fmt.format(Date())}"
                var candidate = baseName
                var index = 1
                while (
                    File(outDir, "$candidate.mp3").exists() ||
                    File(outDir, "$candidate.mp3.part").exists()
                ) {
                    candidate = "${baseName}_$index"
                    index++
                }
                File(outDir, "$candidate.mp3.part") to File(outDir, "$candidate.mp3")
            }

        /**
         * يستعيد أي ملفات .mp3.part متبقية من توقف مفاجئ سابق للتطبيق (مثل إغلاق النظام للعملية عند تغيير الصلاحيات)
         * بشرط ألا تكون قيد الكتابة حاليًا.
         */
        fun recoverOrphanedSegments(ctx: Context) {
            synchronized(fileNamingLock) {
                val outDir = dir(ctx)
                val currentActive = activePartPath
                val partFiles = outDir.listFiles { f ->
                    f.isFile && f.name.endsWith(".mp3.part") && f.absolutePath != currentActive
                } ?: return

                var recoveredAny = false
                for (part in partFiles) {
                    // إذا كان الملف يحتوي على إطارات MP3 صالحة (أكبر من 1 كيلوبايت)
                    if (part.length() >= 1024L) {
                        val finalName = part.name.removeSuffix(".part")
                        var target = File(outDir, finalName)
                        var idx = 1
                        while (target.exists()) {
                            val stem = finalName.removeSuffix(".mp3")
                            target = File(outDir, "${stem}_recovered_$idx.mp3")
                            idx++
                        }
                        if (part.renameTo(target)) {
                            recoveredAny = true
                            UploadWorker.enqueue(ctx.applicationContext, target.absolutePath, force = false)
                        }
                    } else {
                        runCatching { part.delete() }
                    }
                }
                if (recoveredAny) {
                    RecorderState.notifyFilesChanged()
                }
            }
        }
    }

    private val serviceLock = Any()

    @Volatile
    private var running = false

    @Volatile
    private var currentCallState = TelephonyManager.CALL_STATE_IDLE

    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var telephonyManager: TelephonyManager? = null
    private var telephonyCallback: TelephonyCallback? = null
    @Suppress("DEPRECATION")
    private var phoneStateListener: PhoneStateListener? = null

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioModeListener: AudioManager.OnModeChangedListener? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        TelegramManager.ensurePolling(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = Prefs(this)
        when (intent?.action) {
            ACTION_STOP -> {
                prefs.desiredRecording = false
                stopRecordingGracefully()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_NOTIF -> {
                if (running) {
                    RecorderState.notificationsBlocked.value = !areAppNotificationsEnabled(this)
                    promoteToForeground(currentNotificationText())
                } else if (!prefs.desiredRecording) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                return if (prefs.desiredRecording) START_STICKY else START_NOT_STICKY
            }
            ACTION_RESUME_IF_DESIRED -> {
                if (!prefs.desiredRecording) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                start()
                return START_STICKY
            }
            else -> {
                // إما بدء صريح من المستخدم أو إعادة تشغيل تلقائية من النظام (intent == null) بعد تغيير إعدادات الإشعارات
                if (intent == null && !prefs.desiredRecording) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                prefs.desiredRecording = true
                start()
                return START_STICKY
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // الحفاظ على استمرار التسجيل إذا أزال المستخدم التطبيق من قائمة المهام الحديثة
        if (running || Prefs(this).desiredRecording) {
            RecorderState.notificationsBlocked.value = !areAppNotificationsEnabled(this)
            promoteToForeground(currentNotificationText())
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = false
        TelegramManager.stopPolling()
        serviceScope.cancel()
        unregisterCallAndAudioListeners()
        // الانتظار لفترة قصيرة حتى يغلق خيط التسجيل الملف المفتوح بأمان ويحرر WakeLock
        val w = worker
        if (w != null && w.isAlive && Thread.currentThread() !== w) {
            runCatching {
                w.interrupt()
                w.join(3000L)
            }
        }
        releaseWakeLockSafely()
        super.onDestroy()
    }

    private fun currentNotificationText(): String = when {
        RecorderState.activeCallRecording.value -> "مكالمة جارية - تسجيل صوت المكالمة المتاح"
        RecorderState.callPaused.value -> "مكالمة جارية - سيعود التسجيل تلقائيًا بعد انتهائها"
        RecorderState.silentPaused.value -> "سكوت مؤقت - سيعود التسجيل عند وجود صوت"
        else -> "اضغط لفتح التطبيق"
    }

    private fun promoteToForeground(contentText: String) {
        ensureChannel(this)
        RecorderState.notificationsBlocked.value = !areAppNotificationsEnabled(this)

        val stopPi = PendingIntent.getService(
            this,
            0,
            Intent(this, RecorderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val deletePi = PendingIntent.getService(
            this,
            2,
            Intent(this, RecorderService::class.java).setAction(ACTION_REFRESH_NOTIF),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val n = NotificationCompat.Builder(this, "recording")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("جاري التسجيل")
            .setContentText(contentText)
            .setContentIntent(openPi)
            .setDeleteIntent(deletePi)
            .addAction(0, "إيقاف", stopPi)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            // منع انهيار التطبيق إذا رفض النظام ترقية الخدمة في ظروف معينة مع الاستمرار قدر الإمكان
            RecorderState.notificationsBlocked.value = true
        }
    }

    private fun start() {
        synchronized(serviceLock) {
            promoteToForeground(currentNotificationText())
            recoverOrphanedSegments(this)

            if (running && worker?.isAlive == true) {
                return
            }

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                Prefs(this).desiredRecording = false
                endService("صلاحية الميكروفون غير ممنوحة")
                return
            }

            // التأكد من عدم وجود خيط سابق قيد الإغلاق لمنع تداخل عمليتي تسجيل
            val oldWorker = worker
            if (oldWorker != null && oldWorker.isAlive && Thread.currentThread() !== oldWorker) {
                running = false
                runCatching { oldWorker.join(2000L) }
            }

            running = true
            RecorderState.apply {
                recording.value = true
                silentPaused.value = false
                inCall.value = false
                callPaused.value = false
                activeCallRecording.value = false
                statusDetail.value = null
                recordedMs.value = 0L
                level.value = 0f
                error.value = null
                notificationsBlocked.value = !areAppNotificationsEnabled(this@RecorderService)
            }

            acquireWakeLockSafely()
            registerCallAndAudioListeners()

            worker = Thread({ recordLoop() }, "SmartVoiceRecorder-Worker").also { it.start() }
        }
    }

    private fun stopRecordingGracefully() {
        running = false
        val w = worker
        if (w == null || !w.isAlive) {
            endService(null)
        } else {
            runCatching { w.interrupt() }
        }
    }

    private fun acquireWakeLockSafely() {
        try {
            releaseWakeLockSafely()
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "voicerec:rec").apply {
                setReferenceCounted(false)
                acquire(24 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLockSafely() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Exception) {
        } finally {
            wakeLock = null
        }
    }

    private fun registerCallAndAudioListeners() {
        unregisterCallAndAudioListeners()

        // 1. مراقبة حالة المكالمات عبر TelephonyManager الرسمي (إن توفرت صلاحية READ_PHONE_STATE)
        val hasPhonePerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val tm = telephonyManager
        if (tm != null && hasPhonePerm) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                runCatching {
                    @Suppress("DEPRECATION")
                    currentCallState = tm.callState
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        currentCallState = state
                    }
                }
                runCatching {
                    tm.registerTelephonyCallback(mainExecutor, cb)
                    telephonyCallback = cb
                }
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        currentCallState = state
                    }
                }
                runCatching {
                    @Suppress("DEPRECATION")
                    tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                    phoneStateListener = listener
                }
            }
        }

        // 2. مراقبة وضع الصوت عبر AudioManager (يعمل حتى بدون صلاحية الهاتف ويكتشف مكالمات النظام والإنترنت)
        val am = audioManager
        if (am != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val modeListener = AudioManager.OnModeChangedListener { mode: Int ->
                    when (mode) {
                        AudioManager.MODE_RINGTONE -> {
                            if (currentCallState == TelephonyManager.CALL_STATE_IDLE) {
                                currentCallState = TelephonyManager.CALL_STATE_RINGING
                            }
                        }
                        AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> {
                            currentCallState = TelephonyManager.CALL_STATE_OFFHOOK
                        }
                        AudioManager.MODE_NORMAL -> {
                            if (!hasPhonePerm) {
                                currentCallState = TelephonyManager.CALL_STATE_IDLE
                            }
                        }
                    }
                }
                runCatching {
                    am.addOnModeChangedListener(mainExecutor, modeListener)
                    audioModeListener = modeListener
                }
            }

            // 3. إدارة Audio Focus لاكتشاف التداخلات الصوتية والمكالمات
            val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener { change ->
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                        AudioManager.AUDIOFOCUS_LOSS -> {
                            val m = am.mode
                            if (m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION) {
                                currentCallState = TelephonyManager.CALL_STATE_OFFHOOK
                            } else if (m == AudioManager.MODE_RINGTONE) {
                                currentCallState = TelephonyManager.CALL_STATE_RINGING
                            }
                        }
                        AudioManager.AUDIOFOCUS_GAIN -> {
                            if (am.mode == AudioManager.MODE_NORMAL && !hasPhonePerm) {
                                currentCallState = TelephonyManager.CALL_STATE_IDLE
                            }
                        }
                    }
                }
                .build()
            runCatching {
                am.requestAudioFocus(focusReq)
                audioFocusRequest = focusReq
            }
        }
    }

    private fun unregisterCallAndAudioListeners() {
        val tm = telephonyManager
        if (tm != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                telephonyCallback?.let { cb ->
                    runCatching { tm.unregisterTelephonyCallback(cb) }
                }
                telephonyCallback = null
            } else {
                phoneStateListener?.let { l ->
                    runCatching {
                        @Suppress("DEPRECATION")
                        tm.listen(l, PhoneStateListener.LISTEN_NONE)
                    }
                }
                phoneStateListener = null
            }
        }
        val am = audioManager
        if (am != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioModeListener?.let { ml ->
                    runCatching { am.removeOnModeChangedListener(ml) }
                }
                audioModeListener = null
            }
            audioFocusRequest?.let { req ->
                runCatching { am.abandonAudioFocusRequest(req) }
            }
            audioFocusRequest = null
        }
        currentCallState = TelephonyManager.CALL_STATE_IDLE
    }

    /** يحدد حالة المكالمة الفعلية من كلٍ من TelephonyManager و AudioManager */
    private fun resolveEffectiveCallState(): Int {
        val tmState = currentCallState
        val mode = runCatching { audioManager?.mode ?: AudioManager.MODE_NORMAL }
            .getOrDefault(AudioManager.MODE_NORMAL)

        return when {
            tmState == TelephonyManager.CALL_STATE_OFFHOOK ||
                mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION -> TelephonyManager.CALL_STATE_OFFHOOK

            tmState == TelephonyManager.CALL_STATE_RINGING ||
                mode == AudioManager.MODE_RINGTONE -> TelephonyManager.CALL_STATE_RINGING

            else -> TelephonyManager.CALL_STATE_IDLE
        }
    }

    private fun endService(error: String?) {
        synchronized(serviceLock) {
            if (error != null) {
                RecorderState.error.value = error
                Prefs(this).desiredRecording = false
            }
            running = false
            worker = null
            activePartPath = null
            unregisterCallAndAudioListeners()
            RecorderState.apply {
                recording.value = false
                silentPaused.value = false
                inCall.value = false
                callPaused.value = false
                activeCallRecording.value = false
                statusDetail.value = null
                level.value = 0f
            }
            releaseWakeLockSafely()
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            runCatching { stopSelf() }
        }
    }

    /** يفتح AudioRecord مع إعادة المحاولة عند انشغال الميكروفون مؤقتًا */
    private fun createAudioRecordWithFallback(
        preferredSources: List<Int>,
        rate: Int,
        chCfg: Int,
        bufferSize: Int
    ): AudioRecord? {
        for (src in preferredSources) {
            try {
                val ar = AudioRecord(src, rate, chCfg, AudioFormat.ENCODING_PCM_16BIT, bufferSize)
                if (ar.state == AudioRecord.STATE_INITIALIZED) {
                    return ar
                }
                ar.release()
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun recordLoop() {
        val prefs = Prefs(this)
        val rate = prefs.sampleRate
        val stereo = prefs.stereo
        val ch = if (stereo) 2 else 1
        val chCfg = if (stereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val normalSource = when (prefs.audioSource) {
            1 -> MediaRecorder.AudioSource.CAMCORDER
            2 -> MediaRecorder.AudioSource.VOICE_RECOGNITION
            else -> MediaRecorder.AudioSource.MIC
        }
        val chunkFrames = rate / 10 // 100 ملي ثانية
        val minBuf = AudioRecord.getMinBufferSize(rate, chCfg, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) {
            endService("هذه الإعدادات غير مدعومة في جهازك، جرّب تردد أو قناة أخرى")
            return
        }
        val bufSizeBytes = maxOf(minBuf * 2, chunkFrames * ch * 2 * 4)

        val outDir = dir(this)
        val segLimitMs = prefs.segmentMinutes.coerceAtLeast(1) * 60_000L
        val silenceLimitMs = prefs.silenceSeconds.coerceAtLeast(1) * 1000L
        val thresholdDb = -60.0 + (100 - prefs.sensitivity) * 0.3 // حساسية 50 = -45dB

        var record: AudioRecord? = null
        var encoder: Mp3Encoder? = null
        var currentPartFile: File? = null
        var currentFinalFile: File? = null
        var currentSegmentIsCall = false
        var segFrames = 0L
        var segStart = 0L
        var totalFrames = 0L
        var silentMs = 0L
        var paused = false
        val preRoll = ArrayDeque<ShortArray>() // آخر ثانية قبل بداية الكلام

        fun closeSegment() {
            val enc = encoder ?: return
            val partFile = currentPartFile
            val finalFile = currentFinalFile
            encoder = null
            currentPartFile = null
            currentFinalFile = null
            activePartPath = null

            val closedCleanly = runCatching { enc.close() }.getOrDefault(false)
            if (partFile != null && finalFile != null) {
                // لا نعتبر الملف مكتملًا إلا بعد إغلاق المرمّز بنجاح وأن تكون مدته ثانية فأكثر وحجمه غير صفري
                if (closedCleanly && segFrames >= rate && partFile.exists() && partFile.length() > 0L) {
                    val renamed = partFile.renameTo(finalFile)
                    val completedFile = if (renamed) finalFile else partFile
                    if (completedFile.exists() && completedFile.name.endsWith(".mp3")) {
                        RecorderState.segments.value += 1
                        RecorderState.notifyFilesChanged()
                        UploadWorker.enqueue(applicationContext, completedFile.absolutePath, force = false)
                    }
                } else {
                    runCatching { partFile.delete() }
                }
            }
            segFrames = 0L
        }

        fun write(buf: ShortArray, isCallSegment: Boolean) {
            if (encoder == null) {
                val prefix = if (isCallSegment) "CALL" else "REC"
                val (partFile, finalFile) = createUniqueSegmentFiles(outDir, prefix)
                encoder = Mp3Encoder(partFile, rate, prefs.bitrate, stereo)
                currentPartFile = partFile
                currentFinalFile = finalFile
                currentSegmentIsCall = isCallSegment
                activePartPath = partFile.absolutePath
                segStart = SystemClock.elapsedRealtime()
            }
            val frames = buf.size / ch
            if (frames > 0) {
                encoder!!.write(buf, frames)
                segFrames += frames
                totalFrames += frames
            }
        }

        fun releaseCurrentAudioRecord() {
            val r = record ?: return
            record = null
            runCatching {
                if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    r.stop()
                }
            }
            runCatching { r.release() }
        }

        fun openNormalAudioRecord(retries: Int = 5): Boolean {
            releaseCurrentAudioRecord()
            val sources = listOf(normalSource, MediaRecorder.AudioSource.MIC).distinct()
            for (attempt in 1..retries) {
                if (!running) return false
                val ar = createAudioRecordWithFallback(sources, rate, chCfg, bufSizeBytes)
                if (ar != null) {
                    val started = runCatching {
                        ar.startRecording()
                        ar.recordingState == AudioRecord.RECORDSTATE_RECORDING
                    }.getOrDefault(false)
                    if (started) {
                        record = ar
                        return true
                    } else {
                        runCatching { ar.release() }
                    }
                }
                runCatching { Thread.sleep(350L) }
            }
            return false
        }

        fun openCallAudioRecord(): Boolean {
            releaseCurrentAudioRecord()
            // لا نفترض أن VOICE_CALL متاح للتطبيقات العادية؛ نستخدم المصادر الرسمية المتاحة بالترتيب
            val callSources = listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
            for (attempt in 1..4) {
                if (!running) return false
                val ar = createAudioRecordWithFallback(callSources, rate, chCfg, bufSizeBytes)
                if (ar != null) {
                    val started = runCatching {
                        ar.startRecording()
                        ar.recordingState == AudioRecord.RECORDSTATE_RECORDING
                    }.getOrDefault(false)
                    if (started) {
                        record = ar
                        return true
                    } else {
                        runCatching { ar.release() }
                    }
                }
                runCatching { Thread.sleep(300L) }
            }
            return false
        }

        if (!openNormalAudioRecord(retries = 3)) {
            endService("تعذر تشغيل الميكروفون (قد يكون مستخدمًا في تطبيق آخر)")
            return
        }

        var wasInActiveCall = false
        var wasRinging = false
        var consecutiveSilentZeroReadsInCall = 0
        var lastNotifCheckMs = SystemClock.elapsedRealtime()

        try {
            val chunk = ShortArray(chunkFrames * ch)
            while (running) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastNotifCheckMs >= 3000L) {
                    lastNotifCheckMs = now
                    RecorderState.notificationsBlocked.value = !areAppNotificationsEnabled(this)
                }

                val callState = if (prefs.handleCalls) {
                    resolveEffectiveCallState()
                } else {
                    TelephonyManager.CALL_STATE_IDLE
                }

                // 1) حالة رنين مكالمة واردة لم يُرد عليها بعد
                if (callState == TelephonyManager.CALL_STATE_RINGING) {
                    if (!wasRinging) {
                        wasRinging = true
                        encoder?.flushToDisk()
                        RecorderState.inCall.value = true
                        RecorderState.callPaused.value = true
                        RecorderState.activeCallRecording.value = false
                        RecorderState.level.value = 0f
                        RecorderState.statusDetail.value = "مكالمة واردة (رنين) - التسجيل متوقف مؤقتًا"
                        promoteToForeground(currentNotificationText())
                    }
                    runCatching { Thread.sleep(200L) }
                    continue
                }

                // إذا انتهى الرنين دون الرد على المكالمة (RINGING -> IDLE)
                if (wasRinging && callState == TelephonyManager.CALL_STATE_IDLE && !wasInActiveCall) {
                    wasRinging = false
                    RecorderState.inCall.value = false
                    RecorderState.callPaused.value = false
                    RecorderState.activeCallRecording.value = false
                    RecorderState.statusDetail.value = null
                    if (record == null || record?.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        openNormalAudioRecord(retries = 4)
                    }
                    promoteToForeground(currentNotificationText())
                }

                // 2) حالة مكالمة جارية (واردة تم الرد عليها أو صادرة)
                if (callState == TelephonyManager.CALL_STATE_OFFHOOK) {
                    wasRinging = false
                    if (!wasInActiveCall) {
                        wasInActiveCall = true
                        consecutiveSilentZeroReadsInCall = 0
                        // حفظ وإغلاق ملف التسجيل العادي السابق قبل التحول لوضع المكالمة لمنع أي تلف أو تداخل
                        if (encoder != null && !currentSegmentIsCall) {
                            closeSegment()
                        }
                        preRoll.clear()
                        paused = false
                        silentMs = 0L
                        RecorderState.silentPaused.value = false
                        RecorderState.inCall.value = true

                        if (prefs.callMode == 0) {
                            // الوضع 0: تعليق التسجيل العادي أثناء المكالمة واستئنافه تلقائيًا بعد انتهائها
                            releaseCurrentAudioRecord()
                            RecorderState.callPaused.value = true
                            RecorderState.activeCallRecording.value = false
                            RecorderState.level.value = 0f
                            RecorderState.statusDetail.value =
                                "مكالمة جارية - تم تعليق التسجيل مؤقتًا وسيُستأنف تلقائيًا بعد انتهاء المكالمة"
                            promoteToForeground(currentNotificationText())
                        } else {
                            // الوضع 1: التبديل للميكروفون الصوتي المتاح لتسجيل المكالمة في ملف منفصل (مع التعليق التلقائي إن حجز النظام الميكروفون)
                            runCatching { Thread.sleep(250L) }
                            val callMicReady = openCallAudioRecord()
                            if (callMicReady) {
                                RecorderState.callPaused.value = false
                                RecorderState.activeCallRecording.value = true
                                RecorderState.statusDetail.value =
                                    "مكالمة جارية - جاري التسجيل عبر الميكروفون المتاح في ملف مكالمة مستقل"
                            } else {
                                RecorderState.callPaused.value = true
                                RecorderState.activeCallRecording.value = false
                                RecorderState.level.value = 0f
                                RecorderState.statusDetail.value =
                                    "مكالمة جارية - النظام حجز الميكروفون للمكالمة، سيُستأنف التسجيل تلقائيًا فور انتهائها"
                            }
                            promoteToForeground(currentNotificationText())
                        }
                    }

                    // إذا كان التسجيل معلقًا أثناء المكالمة، ننتظر حتى تنتهي المكالمة
                    if (RecorderState.callPaused.value || record == null) {
                        runCatching { Thread.sleep(250L) }
                        continue
                    }
                }

                // 3) الانتقال من مكالمة جارية إلى انتهاء المكالمة (OFFHOOK -> IDLE)
                if (wasInActiveCall && callState == TelephonyManager.CALL_STATE_IDLE) {
                    wasInActiveCall = false
                    wasRinging = false
                    consecutiveSilentZeroReadsInCall = 0
                    // إغلاق ملف المكالمة المستقل إن كان مفتوحًا
                    if (encoder != null && currentSegmentIsCall) {
                        closeSegment()
                    }
                    releaseCurrentAudioRecord()
                    preRoll.clear()
                    paused = false
                    silentMs = 0L
                    RecorderState.inCall.value = false
                    RecorderState.callPaused.value = false
                    RecorderState.activeCallRecording.value = false
                    RecorderState.silentPaused.value = false
                    RecorderState.statusDetail.value = "انتهت المكالمة - جاري استئناف التسجيل العادي..."
                    promoteToForeground(currentNotificationText())

                    // انتظار وجيز لاستقرار مسار الصوت في النظام بعد إغلاق المكالمة ثم إعادة فتح الميكروفون العادي
                    runCatching { Thread.sleep(400L) }
                    if (!openNormalAudioRecord(retries = 8) && running) {
                        RecorderState.error.value = "تعذر استعادة الميكروفون بعد انتهاء المكالمة"
                        break
                    }
                    RecorderState.statusDetail.value = null
                    promoteToForeground(currentNotificationText())
                }

                val activeRecord = record
                if (activeRecord == null) {
                    if (!openNormalAudioRecord(retries = 3)) {
                        RecorderState.error.value = "فقد الاتصال بالميكروفون"
                        break
                    }
                    continue
                }

                val n = activeRecord.read(chunk, 0, chunk.size)
                if (n < 0) {
                    if (wasInActiveCall) {
                        // إذا حدث خطأ قراءة بسبب تقييد النظام للميكروفون أثناء المكالمة، نعلّق التسجيل بأمان حتى تنتهي المكالمة
                        closeSegment()
                        releaseCurrentAudioRecord()
                        RecorderState.callPaused.value = true
                        RecorderState.activeCallRecording.value = false
                        RecorderState.level.value = 0f
                        RecorderState.statusDetail.value =
                            "مكالمة جارية - تم تعليق التسجيل مؤقتًا بسبب حجز النظام للميكروفون وسيُستأنف بعد المكالمة"
                        promoteToForeground(currentNotificationText())
                        continue
                    }
                    // محاولة إعادة تهيئة AudioRecord مرة واحدة قبل إنهاء الخدمة عند حدوث خطأ عابر
                    if (openNormalAudioRecord(retries = 2)) {
                        continue
                    }
                    RecorderState.error.value = "خطأ في قراءة الميكروفون ($n)"
                    break
                }
                if (n == 0) {
                    runCatching { Thread.sleep(20L) }
                    continue
                }
                val data = if (n == chunk.size) chunk else chunk.copyOf(n)

                var sum = 0.0
                var allZero = true
                for (i in 0 until n) {
                    val s = data[i]
                    if (s.toInt() != 0) allZero = false
                    val d = s.toDouble()
                    sum += d * d
                }

                // إذا كنا في وضع تسجيل المكالمة والنظام يكتم الصوت تمامًا (Silenced Mic in Call على أندرويد 10+)
                if (wasInActiveCall && allZero) {
                    consecutiveSilentZeroReadsInCall++
                    if (consecutiveSilentZeroReadsInCall >= 25) { // ~2.5 ثانية من الكتم الكامل من النظام
                        closeSegment()
                        releaseCurrentAudioRecord()
                        RecorderState.callPaused.value = true
                        RecorderState.activeCallRecording.value = false
                        RecorderState.level.value = 0f
                        RecorderState.statusDetail.value =
                            "مكالمة جارية - قيّد النظام الميكروفون أثناء المكالمة، سيُستأنف التسجيل تلقائيًا بعد انتهائها"
                        promoteToForeground(currentNotificationText())
                        continue
                    }
                } else {
                    consecutiveSilentZeroReadsInCall = 0
                }

                val rms = sqrt(sum / n)
                val db = if (rms < 1.0) -90.0 else 20 * log10(rms / 32768.0)
                RecorderState.level.value = ((db + 70) / 70).coerceIn(0.0, 1.0).toFloat()
                val chunkMs = n * 1000L / ch / rate

                if (!prefs.skipSilence || wasInActiveCall) {
                    write(data, isCallSegment = wasInActiveCall)
                } else if (db > thresholdDb) {
                    silentMs = 0L
                    if (paused) {
                        paused = false
                        RecorderState.silentPaused.value = false
                        promoteToForeground(currentNotificationText())
                        while (preRoll.isNotEmpty()) {
                            write(preRoll.removeFirst(), isCallSegment = false)
                        }
                    }
                    write(data, isCallSegment = false)
                } else {
                    silentMs += chunkMs
                    if (!paused) {
                        write(data, isCallSegment = false) // الوقفات القصيرة تتسجل عادي
                        if (silentMs >= silenceLimitMs) {
                            paused = true
                            RecorderState.silentPaused.value = true
                            encoder?.flushToDisk()
                            promoteToForeground(currentNotificationText())
                        }
                    } else {
                        preRoll.addLast(data.copyOf())
                        if (preRoll.size > 10) preRoll.removeFirst()
                        // لو السكوت طال أكثر من دقيقتين نقفل الملف المفتوح عشان يتبعت
                        if (silentMs - silenceLimitMs >= 120_000L) closeSegment()
                    }
                }

                RecorderState.recordedMs.value = totalFrames * 1000L / rate
                if (encoder != null) {
                    val due = if (prefs.countRealTime) {
                        SystemClock.elapsedRealtime() - segStart >= segLimitMs
                    } else {
                        segFrames * 1000L / rate >= segLimitMs
                    }
                    if (due) closeSegment()
                }
            }
        } catch (e: Throwable) {
            if (e !is InterruptedException) {
                RecorderState.error.value = "خطأ أثناء التسجيل: ${e.message}"
            }
        } finally {
            releaseCurrentAudioRecord()
            closeSegment()
            endService(null)
        }
    }
}
