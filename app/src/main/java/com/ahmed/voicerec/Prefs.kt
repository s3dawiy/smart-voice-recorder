package com.ahmed.voicerec

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import java.util.concurrent.ConcurrentHashMap
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** كل الإعدادات. القيم مربوطة بواجهة Compose ومشتركة بين جميع مكونات التطبيق فتتحدث الشاشة تلقائيًا. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    companion object {
        private val intStates = ConcurrentHashMap<String, MutableIntState>()
        private val boolStates = ConcurrentHashMap<String, MutableState<Boolean>>()
        private val strStates = ConcurrentHashMap<String, MutableState<String>>()
    }

    private inner class IntPref(val key: String, val def: Int) : ReadWriteProperty<Any?, Int> {
        private val s: MutableIntState = intStates.getOrPut(key) {
            mutableIntStateOf(sp.getInt(key, def))
        }
        override fun getValue(thisRef: Any?, property: KProperty<*>): Int = s.intValue
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            s.intValue = value
            sp.edit().putInt(key, value).apply()
        }
    }

    private inner class BoolPref(val key: String, val def: Boolean) : ReadWriteProperty<Any?, Boolean> {
        private val s: MutableState<Boolean> = boolStates.getOrPut(key) {
            mutableStateOf(sp.getBoolean(key, def))
        }
        override fun getValue(thisRef: Any?, property: KProperty<*>): Boolean = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            s.value = value
            sp.edit().putBoolean(key, value).commit()
        }
    }

    private inner class StrPref(val key: String, val def: String) : ReadWriteProperty<Any?, String> {
        private val s: MutableState<String> = strStates.getOrPut(key) {
            mutableStateOf(sp.getString(key, def) ?: def)
        }
        override fun getValue(thisRef: Any?, property: KProperty<*>): String = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) {
            s.value = value
            sp.edit().putString(key, value).apply()
        }
    }

    // جودة التسجيل
    var sampleRate by IntPref("sampleRate", 16000)
    var bitrate by IntPref("bitrate", 32)
    var stereo by BoolPref("stereo", false)
    var audioSource by IntPref("audioSource", 0)

    // التقسيم
    var segmentMinutes by IntPref("segmentMinutes", 10)
    var countRealTime by BoolPref("countRealTime", false)

    // السكوت
    var skipSilence by BoolPref("skipSilence", true)
    var silenceSeconds by IntPref("silenceSeconds", 10)
    var sensitivity by IntPref("sensitivity", 50)

    // التعامل مع المكالمات الهاتفية
    var handleCalls by BoolPref("handleCalls", true)
    // 0 = تعليق التسجيل العادي أثناء المكالمة واستئنافه تلقائيًا بعد انتهائها
    // 1 = فصل المكالمة في ملف مستقل عبر الميكروفون المتاح ثم العودة للتسجيل العادي
    var callMode by IntPref("callMode", 0)

    // الرفع التلقائي وسحابة تلجرام
    var autoUpload by BoolPref("autoUpload", true)
    var telegramEnabled by BoolPref("telegramEnabled", true)
    var telegramToken by StrPref("telegramToken", "")
    var telegramOwnerId by StrPref("telegramOwnerId", "")
    var telegramOwnerUsername by StrPref("telegramOwnerUsername", "")
    var telegramApprovedUsers by StrPref("telegramApprovedUsers", "")
    var telegramBlockedUsers by StrPref("telegramBlockedUsers", "")
    var wifiOnly by BoolPref("wifiOnly", false)
    var deleteAfterUpload by BoolPref("deleteAfterUpload", false)

    // التمويه ووضع الملاحظات واستمرارية الخدمة
    var disguiseAppIcon by BoolPref("disguiseAppIcon", false)
    var notesMode by BoolPref("notesMode", false)
    var desiredRecording by BoolPref("desiredRecording", false)
    var resumeAfterBoot by BoolPref("resumeAfterBoot", true)
}
