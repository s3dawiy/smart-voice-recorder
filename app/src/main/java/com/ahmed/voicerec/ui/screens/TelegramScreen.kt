package com.ahmed.voicerec.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.voicerec.Prefs
import com.ahmed.voicerec.TelegramManager
import com.ahmed.voicerec.UploadState
import com.ahmed.voicerec.UploadWorker
import com.ahmed.voicerec.ui.components.CardContainer
import com.ahmed.voicerec.ui.components.MetricStatBox
import com.ahmed.voicerec.ui.components.SectionHeader
import com.ahmed.voicerec.ui.components.SettingsSwitchRow
import com.ahmed.voicerec.ui.components.StatusBadge
import com.ahmed.voicerec.ui.theme.ThemeAmber
import com.ahmed.voicerec.ui.theme.ThemeBlue
import com.ahmed.voicerec.ui.theme.ThemeEmerald
import com.ahmed.voicerec.ui.theme.ThemeRed
import com.ahmed.voicerec.ui.theme.ThemeTextMuted
import com.ahmed.voicerec.ui.theme.ThemeTextPrimary
import com.ahmed.voicerec.ui.theme.ThemeTextSecondary
import kotlinx.coroutines.launch

@Composable
fun TelegramScreen(
    prefs: Prefs,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val liveStatus by TelegramManager.liveStatus.collectAsState()
    val pendingUploads by UploadState.pendingCount.collectAsState()

    var tokenInput by remember { mutableStateOf(prefs.telegramToken) }
    var isTokenVisible by remember { mutableStateOf(false) }
    var connectionFeedback by remember { mutableStateOf("") }
    var isTestingConnection by remember { mutableStateOf(false) }
    var manualOwnerIdInput by remember { mutableStateOf("") }

    val approvedUsers = remember(prefs.telegramApprovedUsers) { TelegramManager.getApprovedList(prefs) }
    val blockedUsers = remember(prefs.telegramBlockedUsers) { TelegramManager.getBlockedList(prefs) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // بطاقة الحالة السحابية الرئيسية (Hero Cloud Header)
        CardContainer(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            borderColor = if (prefs.telegramToken.isNotBlank()) ThemeBlue.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ThemeBlue.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cloud,
                            contentDescription = null,
                            tint = ThemeBlue,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "سحابة تليجرام للتسجيلات",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = ThemeTextPrimary
                        )
                        Text(
                            text = "الحالة: $liveStatus",
                            fontSize = 11.sp,
                            color = if (prefs.telegramToken.isNotBlank()) ThemeEmerald else ThemeTextMuted
                        )
                    }
                }

                StatusBadge(
                    text = if (prefs.telegramToken.isNotBlank()) "متصل" else "غير مقترن",
                    isActive = prefs.telegramToken.isNotBlank(),
                    activeColor = ThemeBlue
                )
            }
        }

        // إحصائيات سريعة لسحابة تليجرام
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatBox(
                title = "قيد الرفع المعلق",
                value = "$pendingUploads",
                icon = Icons.Default.Sync,
                iconTint = if (pendingUploads > 0) ThemeAmber else ThemeEmerald,
                modifier = Modifier.weight(1f)
            )

            MetricStatBox(
                title = "المستخدمين المقبولين",
                value = "${approvedUsers.size + if (prefs.telegramOwnerId.isNotBlank()) 1 else 0}",
                icon = Icons.Default.Group,
                iconTint = ThemeBlue,
                modifier = Modifier.weight(1f)
            )
        }

        // بطاقة إعداد وتوصيل البوت
        CardContainer(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(
                title = "إعداد رمز البوت (Bot Token)",
                subtitle = "احصل على التوكن مجاناً وبدون قيود عبر التحدث مع @BotFather",
                icon = Icons.Default.Key,
                iconTint = ThemeBlue
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = tokenInput,
                onValueChange = {
                    tokenInput = it.trim()
                    prefs.telegramToken = it.trim()
                },
                label = { Text("رمز التوكن السري (Bot Token)", fontSize = 11.sp) },
                placeholder = { Text("مثال: 7123456789:AAH...", fontSize = 11.sp) },
                visualTransformation = if (isTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { isTokenVisible = !isTokenVisible }) {
                        Icon(
                            imageVector = if (isTokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (isTokenVisible) "إخفاء التوكن" else "إظهار التوكن",
                            tint = ThemeTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ThemeBlue,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            // أزرار الفحص والاختبار
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        prefs.telegramToken = tokenInput.trim()
                        TelegramManager.ensurePolling(ctx)
                        isTestingConnection = true
                        connectionFeedback = "جاري الاتصال بخوادم تليجرام..."
                        scope.launch {
                            val (success, message) = TelegramManager.testToken(tokenInput.trim())
                            if (success) {
                                val checkResult = TelegramManager.manualCheckUpdates(ctx)
                                connectionFeedback = "تم بنجاح: البوت متصل ومستعد!\n$checkResult"
                                UploadWorker.retryAllPending(ctx)
                            } else {
                                connectionFeedback = "خطأ في الاتصال: $message"
                            }
                            isTestingConnection = false
                        }
                    },
                    enabled = !isTestingConnection && tokenInput.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ThemeBlue),
                    modifier = Modifier.weight(1f).height(38.dp)
                ) {
                    Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isTestingConnection) "جاري الفحص..." else "حفظ واختبار",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        isTestingConnection = true
                        scope.launch {
                            connectionFeedback = TelegramManager.manualCheckUpdates(ctx)
                            isTestingConnection = false
                        }
                    },
                    enabled = !isTestingConnection && tokenInput.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(38.dp)
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("فحص /start", fontSize = 11.sp)
                }
            }

            if (connectionFeedback.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = connectionFeedback,
                        fontSize = 11.sp,
                        color = if (connectionFeedback.contains("خطأ")) ThemeRed else ThemeBlue,
                        modifier = Modifier.padding(10.dp),
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // رابط فتح BotFather
            TextButton(
                onClick = {
                    runCatching {
                        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/BotFather")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        ctx.startActivity(browserIntent)
                    }
                },
                modifier = Modifier.align(Alignment.End)
            ) {
                Icon(imageVector = Icons.Default.OpenInNew, contentDescription = null, tint = ThemeBlue, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("فتح @BotFather على تليجرام لإنشاء بوت", fontSize = 11.sp, color = ThemeBlue)
            }
        }

        // بطاقة المالك المسجل (Owner Verification)
        CardContainer(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(
                title = "مالك البوت وصاحب الصلاحية الكاملة",
                subtitle = "أول شخص يرسل /start للبوت يتم تسجيله تلقائياً كمالك دائم",
                icon = Icons.Default.Person,
                iconTint = ThemeEmerald
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (prefs.telegramOwnerId.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ThemeEmerald.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, ThemeEmerald.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "المالك الحالي:",
                                fontSize = 11.sp,
                                color = ThemeTextMuted
                            )
                            Text(
                                text = prefs.telegramOwnerUsername.ifBlank { "مالك مسجل" },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ThemeEmerald
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "معرّف المالك (ID):", fontSize = 11.sp, color = ThemeTextMuted)
                            Text(
                                text = prefs.telegramOwnerId,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = ThemeTextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                TelegramManager.sendTextMessage(
                                    prefs.telegramToken,
                                    prefs.telegramOwnerId,
                                    "🔔 اختبار اتصال ناجح: تطبيق المسجل الذكي متصل ومقترن بحسابك بشكل ممتاز."
                                )
                                Toast.makeText(ctx, "تم إرسال رسالة تجريبية لحسابك على تليجرام", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(36.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("إرسال تجربة", fontSize = 11.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            prefs.telegramOwnerId = ""
                            prefs.telegramOwnerUsername = ""
                            Toast.makeText(ctx, "تمت إعادة تعيين المالك. أول شخص يرسل /start سيكون هو المالك الجديد", Toast.LENGTH_LONG).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ThemeRed),
                        modifier = Modifier.weight(1f).height(36.dp)
                    ) {
                        Text("إعادة تعيين المالك", fontSize = 11.sp)
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "بانتظار اقتران المالك: افتح البوت في تليجرام واضغط Start، ثم اضغط على زر (فحص /start) بالأعلى.",
                            fontSize = 11.sp,
                            color = ThemeTextMuted,
                            lineHeight = 16.sp
                        )

                        Text(
                            text = "أو أدخل ID حسابك يدوياً إذا كنت تعرفه:",
                            fontSize = 11.sp,
                            color = ThemeTextSecondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = manualOwnerIdInput,
                                onValueChange = { manualOwnerIdInput = it.trim() },
                                placeholder = { Text("معرف الحساب (مثال: 987654321)", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(46.dp)
                            )

                            Button(
                                onClick = {
                                    if (manualOwnerIdInput.isNotBlank()) {
                                        prefs.telegramOwnerId = manualOwnerIdInput.trim()
                                        prefs.telegramOwnerUsername = "مالك يدوي"
                                        scope.launch {
                                            TelegramManager.sendTextMessage(
                                                prefs.telegramToken,
                                                prefs.telegramOwnerId,
                                                "أهلاً بك! تم تعيينك كمالك للبوت يدوياً بنجاح."
                                            )
                                            TelegramManager.sendPastRecordingsToUser(ctx, prefs.telegramOwnerId)
                                        }
                                        Toast.makeText(ctx, "تم حفظ المالك وتفعيل الاقتران", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ThemeEmerald),
                                modifier = Modifier.height(46.dp)
                            ) {
                                Text("تأكيد", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // إدارة المستخدمين والمحظورين
        if (blockedUsers.isNotEmpty() || approvedUsers.isNotEmpty()) {
            CardContainer(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "إدارة المستخدمين والمحظورين",
                    icon = Icons.Default.Block,
                    iconTint = ThemeAmber
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (blockedUsers.isNotEmpty()) {
                    Text("المحظورون من استخدام البوت (${blockedUsers.size}):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ThemeRed)
                    blockedUsers.forEach { blockedId ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "ID: $blockedId", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = ThemeTextPrimary)
                            TextButton(
                                onClick = {
                                    val newBlocked = blockedUsers.filter { it != blockedId }
                                    TelegramManager.saveBlockedList(prefs, newBlocked)
                                    Toast.makeText(ctx, "تم فك حظر المستخدم $blockedId", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("فك الحظر", fontSize = 11.sp, color = ThemeEmerald)
                            }
                        }
                    }
                }

                if (approvedUsers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("المصرح لهم (${approvedUsers.size}):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ThemeEmerald)
                    approvedUsers.forEach { approvedId ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "ID: $approvedId", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = ThemeTextPrimary)
                            TextButton(
                                onClick = {
                                    val newApproved = approvedUsers.filter { it != approvedId }
                                    TelegramManager.saveApprovedList(prefs, newApproved)
                                    Toast.makeText(ctx, "تم إلغاء تصريح المستخدم $approvedId", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("إلغاء التصريح", fontSize = 11.sp, color = ThemeRed)
                            }
                        }
                    }
                }
            }
        }

        // خيارات التزامن والرفع السحابي
        CardContainer(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(
                title = "خيارات الرفع التلقائي",
                subtitle = "تحديد قواعد استهلاك البيانات والتخزين السحابي",
                icon = Icons.Default.Cloud,
                iconTint = ThemeEmerald
            )

            Spacer(modifier = Modifier.height(8.dp))

            SettingsSwitchRow(
                title = "تفعيل الرفع التلقائي",
                description = "رفع كل تسجيل مكتمل فوراً إلى سحابة تليجرام",
                checked = prefs.autoUpload,
                onCheckedChange = { prefs.autoUpload = it }
            )

            SettingsSwitchRow(
                title = "الرفع عبر شبكة Wi-Fi فقط",
                description = "توفير باقة بيانات الهاتف وعدم الرفع إلا عند الاتصال بشبكة واي فاي",
                checked = prefs.wifiOnly,
                onCheckedChange = { prefs.wifiOnly = it }
            )

            SettingsSwitchRow(
                title = "حذف الملف محلياً بعد الرفع الناجح",
                description = "توفير مساحة الذاكرة على الهاتف بعد تأكيد وصول التسجيل لتليجرام",
                checked = prefs.deleteAfterUpload,
                onCheckedChange = { prefs.deleteAfterUpload = it }
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
