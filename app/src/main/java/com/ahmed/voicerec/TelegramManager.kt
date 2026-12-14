package com.ahmed.voicerec

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object TelegramManager {

    private const val TAG = "TelegramManager"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val internalScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var pollingJob: Job? = null
    private var lastUpdateId: Long = 0L
    private var webhookCleared: Boolean = false

    val liveStatus = MutableStateFlow("متوقف")

    fun getApprovedList(prefs: Prefs): List<String> =
        prefs.telegramApprovedUsers.split(",").map { it.trim() }.filter { it.isNotBlank() }

    fun getBlockedList(prefs: Prefs): List<String> =
        prefs.telegramBlockedUsers.split(",").map { it.trim() }.filter { it.isNotBlank() }

    fun saveApprovedList(prefs: Prefs, list: List<String>) {
        prefs.telegramApprovedUsers = list.distinct().joinToString(",")
    }

    fun saveBlockedList(prefs: Prefs, list: List<String>) {
        prefs.telegramBlockedUsers = list.distinct().joinToString(",")
    }

    /** كيبورد التحكم الدائم الخاص بالمالك */
    fun getOwnerKeyboardJson(): String {
        val keyboard = JSONArray().apply {
            put(JSONArray().apply {
                put(JSONObject().put("text", "📊 إحصائيات ومستخدمين"))
                put(JSONObject().put("text", "📦 إعادة إرسال الأرشيف"))
            })
            put(JSONArray().apply {
                put(JSONObject().put("text", "👥 قائمة المصرح لهم"))
                put(JSONObject().put("text", "🚫 إدارة المحظورين"))
            })
            put(JSONArray().apply {
                put(JSONObject().put("text", "🔄 فحص الحالة"))
            })
        }
        return JSONObject().apply {
            put("keyboard", keyboard)
            put("resize_keyboard", true)
            put("is_persistent", true)
        }.toString()
    }

    /** تشغيل الاستماع للبوت بشكل دائم في الخلفية فور تشغيل التطبيق */
    fun ensurePolling(context: Context) {
        if (pollingJob?.isActive == true) return
        val appCtx = context.applicationContext

        pollingJob = internalScope.launch {
            Log.d(TAG, "Starting Telegram polling loop...")
            liveStatus.value = "جاري الاتصال بالسيرفر..."

            while (isActive) {
                val prefs = Prefs(appCtx)
                val token = prefs.telegramToken.trim()

                if (prefs.telegramEnabled && token.isNotBlank()) {
                    // مسح أي Webhook قديم لتفادي تعارض getUpdates
                    if (!webhookCleared) {
                        clearWebhook(token)
                        webhookCleared = true
                    }

                    runCatching {
                        liveStatus.value = if (prefs.telegramOwnerId.isBlank()) {
                            "🟢 متصل: بانتظار ضغط /start في تيليجرام"
                        } else {
                            "🟢 متصل ويستمع (المالك: ${prefs.telegramOwnerUsername})"
                        }
                        pollUpdatesOnce(appCtx, prefs)
                    }.onFailure { e ->
                        Log.e(TAG, "Error in pollUpdatesOnce", e)
                        liveStatus.value = "⚠️ تعذر الاتصال: ${e.message}"
                        delay(4000)
                    }
                } else {
                    liveStatus.value = if (!prefs.telegramEnabled) "معطّل من الإعدادات" else "بانتظار إدخال رمز البوت"
                    delay(3000)
                }
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        liveStatus.value = "متوقف"
    }

    private suspend fun clearWebhook(token: String) = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.telegram.org/bot$token/deleteWebhook"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                Log.d(TAG, "deleteWebhook result: ${res.code}")
            }
        }
    }

    /** فحص يدوي فوري للرسائل الجديدة مع إرجاع تقرير نصي */
    suspend fun manualCheckUpdates(ctx: Context): String = withContext(Dispatchers.IO) {
        val prefs = Prefs(ctx)
        val token = prefs.telegramToken.trim()
        if (token.isBlank()) return@withContext "يرجى كتابة رمز البوت أولاً"

        ensurePolling(ctx)
        clearWebhook(token)

        try {
            val count = pollUpdatesOnce(ctx, prefs)
            if (count > 0) {
                if (prefs.telegramOwnerId.isNotBlank()) {
                    "✓ تم بنجاح! تم التعرف على المالك: ${prefs.telegramOwnerUsername} (ID: ${prefs.telegramOwnerId})"
                } else {
                    "✓ تم معالجة $count تحديث من البوت"
                }
            } else {
                if (prefs.telegramOwnerId.isNotBlank()) {
                    "✓ البوت متصل والمالك مسجل: ${prefs.telegramOwnerUsername}"
                } else {
                    "✓ البوت متصل بالإنترنت بنجاح ولكن لم يتم استلام رسالة /start بعد. افتح البوت في تيليجرام واضغط Start ثم أعد الضغط هنا."
                }
            }
        } catch (e: Exception) {
            "فشل الاتصال: ${e.message}"
        }
    }

    private suspend fun pollUpdatesOnce(ctx: Context, prefs: Prefs): Int {
        val token = prefs.telegramToken.trim()
        if (token.isBlank()) return 0

        val offsetParam = if (lastUpdateId > 0L) "&offset=$lastUpdateId" else ""
        val url = "https://api.telegram.org/bot$token/getUpdates?timeout=10$offsetParam"
        val req = Request.Builder().url(url).get().build()

        val respStr = withContext(Dispatchers.IO) {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val err = res.body?.string().orEmpty()
                    Log.e(TAG, "getUpdates failed: ${res.code} - $err")
                    null
                } else {
                    res.body?.string()
                }
            }
        } ?: return 0

        val root = JSONObject(respStr)
        if (!root.optBoolean("ok")) {
            Log.e(TAG, "getUpdates returned ok=false: $respStr")
            return 0
        }
        val updates = root.optJSONArray("result") ?: return 0

        var processedCount = 0
        for (i in 0 until updates.length()) {
            val update = updates.getJSONObject(i)
            val updateId = update.optLong("update_id", 0L)
            if (updateId > 0L) {
                lastUpdateId = updateId + 1
            }

            if (update.has("message")) {
                handleIncomingMessage(ctx, prefs, token, update.getJSONObject("message"))
                processedCount++
            } else if (update.has("callback_query")) {
                handleCallbackQuery(ctx, prefs, token, update.getJSONObject("callback_query"))
                processedCount++
            }
        }
        return processedCount
    }

    private suspend fun handleIncomingMessage(ctx: Context, prefs: Prefs, token: String, message: JSONObject) {
        val chat = message.optJSONObject("chat") ?: return
        val from = message.optJSONObject("from") ?: return
        val chatId = (chat.opt("id") ?: "").toString()
        val fromId = (from.opt("id") ?: "").toString()
        val text = message.optString("text", "").trim()
        val firstName = from.optString("first_name", "مستخدم")
        val username = from.optString("username", "")

        if (chatId.isBlank() || fromId.isBlank()) return

        Log.d(TAG, "Incoming message from $fromId (@$username): $text")

        val ownerId = prefs.telegramOwnerId.trim()
        val approved = getApprovedList(prefs)
        val blocked = getBlockedList(prefs)

        // 1. إذا كان المستخدم محظورًا
        if (fromId in blocked) {
            sendTextMessage(token, chatId, "🚫 عذراً، تم حظرك من استخدام هذا البوت.")
            return
        }

        // 2. إذا لم يكن هناك مالك بعد (أول شخص يدخل ويضغط /start يصبح هو المالك تلقائيًا)
        if (ownerId.isBlank()) {
            val fullName = listOf(firstName, from.optString("last_name", "")).filter { it.isNotBlank() }.joinToString(" ")
            val userTag = if (username.isNotBlank()) "@$username" else "بدون يوزر"
            prefs.telegramOwnerId = fromId
            prefs.telegramOwnerUsername = if (username.isNotBlank()) "@$username" else fullName

            val welcomeMsg = """
                👑 أهلاً بك! أنت مالك هذا البوت.
                
                • 👤 الاسم: $fullName
                • 🔗 اليوزر: $userTag
                • 🆔 المعرّف (ID): $fromId
                
                من الآن فصاعداً:
                - ستصلك كافة التسجيلات الصوتية هنا فور انتهائها تلقائياً.
                - لا يمكن لأي شخص غريب استخدام البوت أو استلام التسجيلات إلا بموافقتك.
                - يمكنك التحكم الكامل عبر لوحة الأزرار التي ظهرت لك بالأسفل.
                - جاري فحص وإرسال التسجيلات السابقة المتوفرة بالتطبيق لك الآن...
            """.trimIndent()

            sendTextMessage(token, chatId, welcomeMsg, getOwnerKeyboardJson())

            // إرسال الأرشيف السابق للمالك في خيط منفصل لتفادي حظر الاستماع
            internalScope.launch(Dispatchers.IO) {
                val count = sendPastRecordingsToUser(ctx, fromId)
                if (count > 0) {
                    sendTextMessage(token, chatId, "✓ تم الانتهاء من إرسال $count تسجيل صوتي سابق بنجاح.", getOwnerKeyboardJson())
                }
            }
            return
        }

        // 3. إذا كان المرسل هو المالك المسجل
        if (fromId == ownerId) {
            when {
                text == "📊 إحصائيات ومستخدمين" || text.startsWith("/users") || text.startsWith("/stats") -> {
                    val recDir = RecorderService.dir(ctx)
                    val fileCount = recDir.listFiles { f ->
                        f.isFile && f.extension.equals("mp3", ignoreCase = true) && !f.name.endsWith(".part")
                    }?.size ?: 0

                    val statsMsg = """
                        📊 إحصائيات النظام ومستخدمي البوت:
                        
                        • 👑 المالك: ${prefs.telegramOwnerUsername}
                        • 🆔 المعرف: $ownerId
                        • 👥 عدد المصرح لهم: ${approved.size} مستخدم
                        • 🚫 عدد المحظورين: ${blocked.size} مستخدم
                        • 📁 إجمالي التسجيلات المتوفرة محلياً: $fileCount تسجيل
                    """.trimIndent()
                    sendTextMessage(token, chatId, statsMsg, getOwnerKeyboardJson())
                }
                text == "🚫 إدارة المحظورين" || text.startsWith("/blocked") -> {
                    if (blocked.isEmpty()) {
                        sendTextMessage(token, chatId, "🚫 لا يوجد أي مستخدم محظور حالياً في النظام.", getOwnerKeyboardJson())
                    } else {
                        val inlineKeyboard = JSONObject().apply {
                            val rows = JSONArray()
                            for (bId in blocked) {
                                val row = JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("text", "🔓 فك حظر: $bId")
                                        put("callback_data", "unblk_$bId")
                                    })
                                }
                                rows.put(row)
                            }
                            put("inline_keyboard", rows)
                        }
                        sendTextMessage(token, chatId, "🚫 قائمة المستخدمين المحظورين (${blocked.size}):\nاضغط على زر (فك حظر) لإعادة السماح للمستخدم فوراً:", inlineKeyboard.toString())
                    }
                }
                text == "👥 قائمة المصرح لهم" || text.startsWith("/approved") -> {
                    if (approved.isEmpty()) {
                        sendTextMessage(token, chatId, "👥 لا يوجد مستخدمين إضافيين مصرح لهم حالياً (أنت المالك الوحيد).", getOwnerKeyboardJson())
                    } else {
                        val inlineKeyboard = JSONObject().apply {
                            val rows = JSONArray()
                            for (aId in approved) {
                                val row = JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("text", "🚫 إلغاء وحظر: $aId")
                                        put("callback_data", "blk_$aId")
                                    })
                                }
                                rows.put(row)
                            }
                            put("inline_keyboard", rows)
                        }
                        sendTextMessage(token, chatId, "👥 قائمة المصرح لهم باستلام التسجيلات (${approved.size}):\nيمكنك إلغاء تصريح أي شخص وحظره بالضغط على الزر أدناه:", inlineKeyboard.toString())
                    }
                }
                text == "📦 إعادة إرسال الأرشيف" || text == "/resend" -> {
                    sendTextMessage(token, chatId, "⏳ جاري إرسال جميع التسجيلات السابقة لك...", getOwnerKeyboardJson())
                    internalScope.launch(Dispatchers.IO) {
                        val count = sendPastRecordingsToUser(ctx, ownerId)
                        sendTextMessage(token, chatId, "✓ تم الانتهاء من إرسال $count تسجيل سابق بنجاح.", getOwnerKeyboardJson())
                    }
                }
                else -> {
                    val fullName = listOf(firstName, from.optString("last_name", "")).filter { it.isNotBlank() }.joinToString(" ")
                    val userTag = if (username.isNotBlank()) "@$username" else "بدون يوزر"

                    val statusMsg = """
                        👑 أهلاً بك! أنت مالك هذا البوت.
                        
                        • 👤 الاسم: $fullName
                        • 🔗 اليوزر: $userTag
                        • 🆔 المعرّف (ID): $fromId
                        
                        ✅ البوت متصل بالتطبيق ويعمل بنجاح.
                        استخدم أزرار القائمة بالأسفل للتحكم في البوت والمستخدمين.
                    """.trimIndent()
                    sendTextMessage(token, chatId, statusMsg, getOwnerKeyboardJson())
                }
            }
            return
        }

        // 4. إذا كان المرسل شخص مصرح له مسبقاً
        if (fromId in approved) {
            sendTextMessage(token, chatId, "✅ مرحباً بك! حسابك مصرح له، وستصلك التسجيلات الجديدة تلقائياً فور اكتمالها.")
            return
        }

        // 5. شخص غريب جديد يطلب الدخول: إشعار الغريب وإرسال تنبيه فوري للمالك
        val userDisplay = if (username.isNotBlank()) "@$username" else firstName
        val strangerMsg = """
            ⏳ عذراً، هذا البوت خاص جداً ونظام التسجيل مغلق.
            تم إرسال طلب انضمام باسمك ($userDisplay) إلى المالك.
            بانتظار موافقة المالك لتفعيل الحساب...
        """.trimIndent()
        sendTextMessage(token, chatId, strangerMsg)

        // إرسال طلب للمالك
        val alertMsg = """
            ⚠️ طلب انضمام جديد للبوت:
            
            • 👤 الاسم: $firstName
            • 🔗 اليوزر: ${if (username.isNotBlank()) "@$username" else "بدون يوزر"}
            • 🆔 المعرّف (ID): $fromId
            
            هل تريد السماح له بالوصول واستلام التسجيلات ومشاركته الأرشيف السابق؟
        """.trimIndent()

        val inlineKeyboard = JSONObject().apply {
            val row = JSONArray().apply {
                put(JSONObject().apply {
                    put("text", "✅ قبول ومشاركة الأرشيف")
                    put("callback_data", "app_$fromId")
                })
                put(JSONObject().apply {
                    put("text", "🚫 حظر نهائي")
                    put("callback_data", "blk_$fromId")
                })
            }
            put("inline_keyboard", JSONArray().put(row))
        }

        sendTextMessage(token, ownerId, alertMsg, inlineKeyboard.toString())
    }

    private suspend fun handleCallbackQuery(ctx: Context, prefs: Prefs, token: String, cb: JSONObject) {
        val queryId = cb.optString("id", "")
        val from = cb.optJSONObject("from") ?: return
        val fromId = (from.opt("id") ?: "").toString()
        val data = cb.optString("data", "")
        val msgObj = cb.optJSONObject("message")
        val messageId = msgObj?.optLong("message_id", 0L) ?: 0L
        val ownerId = prefs.telegramOwnerId.trim()

        if (fromId != ownerId) {
            answerCallbackQuery(token, queryId, "عذراً، هذا الإجراء مخصص لمالك البوت فقط.")
            return
        }

        if (data.startsWith("app_")) {
            val targetId = data.removePrefix("app_")
            val currentApproved = getApprovedList(prefs).toMutableList()
            val currentBlocked = getBlockedList(prefs).toMutableList()

            currentBlocked.remove(targetId)
            if (targetId !in currentApproved) currentApproved.add(targetId)
            saveApprovedList(prefs, currentApproved)
            saveBlockedList(prefs, currentBlocked)

            answerCallbackQuery(token, queryId, "تم قبول المستخدم ومشاركته الأرشيف بنجاح")
            if (messageId != 0L) {
                editMessageText(token, ownerId, messageId, "✅ تم قبول المستخدم ($targetId) ومشاركته أرشيف التسجيلات بنجاح.")
            }

            sendTextMessage(token, targetId, "🎉 تمت الموافقة على طلبك من قِبل المالك بنجاح!\nجاري الآن إرسال جميع التسجيلات السابقة لك...")
            internalScope.launch(Dispatchers.IO) {
                val c = sendPastRecordingsToUser(ctx, targetId)
                sendTextMessage(token, targetId, "✓ اكتمل استلام الأرشيف ($c تسجيل). ستصلك أي تسجيلات جديدة تلقائياً.")
            }

        } else if (data.startsWith("blk_")) {
            val targetId = data.removePrefix("blk_")
            val currentApproved = getApprovedList(prefs).toMutableList()
            val currentBlocked = getBlockedList(prefs).toMutableList()

            currentApproved.remove(targetId)
            if (targetId !in currentBlocked) currentBlocked.add(targetId)
            saveApprovedList(prefs, currentApproved)
            saveBlockedList(prefs, currentBlocked)

            answerCallbackQuery(token, queryId, "تم حظر المستخدم نهائياً.")
            if (messageId != 0L) {
                editMessageText(token, ownerId, messageId, "🚫 تم حظر المستخدم ($targetId) بنجاح. يمكنك فك حظره لاحقاً من قائمة (إدارة المحظورين).")
            }

            sendTextMessage(token, targetId, "🚫 عذراً، تم إلغاء صلاحيتك وحظرك من هذا البوت.")
        } else if (data.startsWith("unblk_")) {
            val targetId = data.removePrefix("unblk_")
            val currentBlocked = getBlockedList(prefs).toMutableList()
            currentBlocked.remove(targetId)
            saveBlockedList(prefs, currentBlocked)

            answerCallbackQuery(token, queryId, "تم فك الحظر عن $targetId بنجاح")
            if (messageId != 0L) {
                editMessageText(token, ownerId, messageId, "🔓 تم فك الحظر عن المستخدم ($targetId) بنجاح.")
            }

            sendTextMessage(token, targetId, "🎉 تم فك الحظر عن حسابك في هذا البوت. يمكنك الآن الضغط على /start لطلب الانضمام مجدداً.")
        }
    }

    /** يرسل كافة الملفات الصوتية المسجلة سابقاً في التطبيق إلى مستخدم معين */
    suspend fun sendPastRecordingsToUser(ctx: Context, targetChatId: String): Int = withContext(Dispatchers.IO) {
        val prefs = Prefs(ctx)
        val token = prefs.telegramToken.trim()
        if (token.isBlank()) return@withContext 0

        val recDir = RecorderService.dir(ctx)
        val mp3Files = recDir.listFiles { f ->
            f.isFile && f.extension.equals("mp3", ignoreCase = true) &&
                !f.name.endsWith(".part") &&
                f.absolutePath != RecorderService.activePartPath &&
                f.length() > 0L
        }?.sortedBy { it.lastModified() } ?: emptyList()

        var count = 0
        for (f in mp3Files) {
            val ok = sendSingleAudio(token, targetChatId, f, isArchive = true)
            if (ok) count++
            delay(400)
        }
        count
    }

    /** رفع ملف صوتي مكتمل إلى المالك وجميع المصرح لهم */
    suspend fun uploadAudio(ctx: Context, file: File): Boolean = withContext(Dispatchers.IO) {
        val prefs = Prefs(ctx)
        if (!prefs.telegramEnabled) return@withContext false
        val token = prefs.telegramToken.trim()
        if (token.isBlank()) return@withContext false

        val ownerId = prefs.telegramOwnerId.trim()
        val approved = getApprovedList(prefs)

        val recipients = buildList {
            if (ownerId.isNotBlank()) add(ownerId)
            addAll(approved)
        }.distinct()

        if (recipients.isEmpty()) {
            Log.w(TAG, "No Telegram recipients yet (Owner not claimed)")
            return@withContext false
        }

        var anySuccess = false
        for (r in recipients) {
            val ok = sendSingleAudio(token, r, file, isArchive = false)
            if (ok) anySuccess = true
            delay(300)
        }
        anySuccess
    }

    private suspend fun sendSingleAudio(token: String, chatId: String, file: File, isArchive: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val dateStr = SimpleDateFormat("yyyy/MM/dd hh:mm a", Locale.getDefault()).format(Date(file.lastModified()))
            val sizeKb = file.length() / 1024
            val prefix = if (isArchive) "📦 [أرشيف سابق]" else "🎙️ [تسجيل جديد]"
            val caption = "$prefix\n📁 الملف: ${file.name}\n⏱️ الحجم: ${sizeKb}KB\n📅 التاريخ: $dateStr"

            val mediaType = "audio/mpeg".toMediaTypeOrNull()
            val fileBody = file.asRequestBody(mediaType)

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId)
                .addFormDataPart("audio", file.name, fileBody)
                .addFormDataPart("caption", caption)
                .addFormDataPart("title", file.nameWithoutExtension)
                .addFormDataPart("performer", "المسجل الذكي")
                .build()

            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendAudio")
                .post(body)
                .build()

            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    true
                } else {
                    val err = res.body?.string().orEmpty()
                    Log.w(TAG, "sendAudio failed: ${res.code} - $err, trying sendDocument")
                    sendSingleDocument(token, chatId, file, caption)
                }
            }
        }.getOrDefault(false)
    }

    private suspend fun sendSingleDocument(token: String, chatId: String, file: File, caption: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val mediaType = "application/octet-stream".toMediaTypeOrNull()
            val fileBody = file.asRequestBody(mediaType)

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId)
                .addFormDataPart("document", file.name, fileBody)
                .addFormDataPart("caption", caption)
                .build()

            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendDocument")
                .post(body)
                .build()

            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun sendTextMessage(token: String, chatId: String, text: String, replyMarkupJson: String? = null): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val formBuilder = FormBody.Builder()
                .add("chat_id", chatId)
                .add("text", text)

            if (replyMarkupJson != null) {
                formBuilder.add("reply_markup", replyMarkupJson)
            }

            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendMessage")
                .post(formBuilder.build())
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val err = res.body?.string().orEmpty()
                    Log.e(TAG, "sendMessage failed (${res.code}): $err")
                    false
                } else {
                    true
                }
            }
        }.getOrElse {
            Log.e(TAG, "sendMessage exception", it)
            false
        }
    }

    private suspend fun editMessageText(token: String, chatId: String, messageId: Long, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("chat_id", chatId)
                .add("message_id", messageId.toString())
                .add("text", text)
                .build()

            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/editMessageText")
                .post(form)
                .build()

            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private suspend fun answerCallbackQuery(token: String, queryId: String, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("callback_query_id", queryId)
                .add("text", text)
                .add("show_alert", "true")
                .build()

            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/answerCallbackQuery")
                .post(form)
                .build()

            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /** التحقق من صحة التوكن وإرجاع اسم البوت */
    suspend fun testToken(token: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.telegram.org/bot${token.trim()}/getMe")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    false to "فشل الاتصال: كود ${res.code}"
                } else {
                    val root = JSONObject(res.body?.string().orEmpty())
                    if (root.optBoolean("ok")) {
                        val result = root.getJSONObject("result")
                        val botName = result.optString("first_name", "Telegram Bot")
                        val username = result.optString("username", "")
                        true to "$botName (@$username)"
                    } else {
                        false to root.optString("description", "توكن غير صالح")
                    }
                }
            }
        }.getOrElse { false to (it.message ?: "خطأ غير متوقع في الشبكة") }
    }
}
