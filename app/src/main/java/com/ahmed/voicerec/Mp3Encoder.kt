package com.ahmed.voicerec

import com.naman14.androidlame.AndroidLame
import com.naman14.androidlame.LameBuilder
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** يلف مكتبة LAME مع إدارة آمنة للذاكرة المؤقتة وضمان إغلاق الملفات دون تلف. */
class Mp3Encoder(file: File, sampleRate: Int, bitrate: Int, private val stereo: Boolean) {
    init {
        file.parentFile?.mkdirs()
    }

    private val fos = FileOutputStream(file)
    private val out = BufferedOutputStream(fos, 32 * 1024)
    private val lame: AndroidLame = LameBuilder()
        .setInSampleRate(sampleRate)
        .setOutSampleRate(sampleRate)
        .setOutBitrate(bitrate)
        .setOutChannels(if (stereo) 2 else 1)
        .build()
    private var mp3Buf = ByteArray(65536)

    @Volatile
    private var closed = false
    private var bytesSinceSync = 0L

    /** pcm: عينات 16-bit (متداخلة لو ستيريو) و frames = عدد العينات لكل قناة */
    @Synchronized
    fun write(pcm: ShortArray, frames: Int) {
        if (closed || frames <= 0) return
        val requiredBufSize = (frames * 4) + 7200
        if (mp3Buf.size < requiredBufSize) {
            mp3Buf = ByteArray(maxOf(requiredBufSize, mp3Buf.size * 2))
        }
        val n = if (stereo) {
            lame.encodeBufferInterLeaved(pcm, frames, mp3Buf)
        } else {
            lame.encode(pcm, pcm, frames, mp3Buf)
        }
        if (n < 0) {
            throw IOException("خطأ في ترميز الصوت MP3 (رمز الخطأ: $n)")
        }
        if (n > 0) {
            out.write(mp3Buf, 0, n)
            bytesSinceSync += n
            // تفريغ دوري للقرص لتقليل فقدان أي بيانات عند التوقف المفاجئ للتطبيق أو الخدمة
            if (bytesSinceSync >= 16 * 1024) {
                out.flush()
                bytesSinceSync = 0L
            }
        }
    }

    /** تفريغ فوري للبيانات المكتوبة إلى نظام الملفات */
    @Synchronized
    fun flushToDisk() {
        if (closed) return
        runCatching {
            out.flush()
            fos.fd.sync()
        }
    }

    /** يغلق المرمّز والملف بأمان تام. يرجع true إذا اكتمل الإغلاق والحفظ بنجاح. */
    @Synchronized
    fun close(): Boolean {
        if (closed) return true
        closed = true
        var flushOk = true
        try {
            val n = runCatching { lame.flush(mp3Buf) }.getOrElse {
                flushOk = false
                0
            }
            if (n > 0) {
                out.write(mp3Buf, 0, n)
            } else if (n < 0) {
                flushOk = false
            }
            out.flush()
            runCatching { fos.fd.sync() }
        } catch (_: Exception) {
            flushOk = false
        } finally {
            runCatching { out.close() }
            runCatching { fos.close() }
            runCatching { lame.close() }
        }
        return flushOk
    }
}
