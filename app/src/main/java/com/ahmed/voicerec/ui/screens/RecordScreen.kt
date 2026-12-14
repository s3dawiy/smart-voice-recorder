package com.ahmed.voicerec.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ahmed.voicerec.AppIconManager
import com.ahmed.voicerec.Prefs
import com.ahmed.voicerec.RecorderService
import com.ahmed.voicerec.RecorderState
import com.ahmed.voicerec.UploadState
import com.ahmed.voicerec.UploadWorker
import com.ahmed.voicerec.areAppNotificationsEnabled
import com.ahmed.voicerec.ui.components.CardContainer
import com.ahmed.voicerec.ui.components.LiveAudioVisualizer
import com.ahmed.voicerec.ui.components.MetricStatBox
import com.ahmed.voicerec.ui.components.PulseRecordingButton
import com.ahmed.voicerec.ui.components.StatusBadge
import com.ahmed.voicerec.ui.theme.ThemeAmber
import com.ahmed.voicerec.ui.theme.ThemeBlue
import com.ahmed.voicerec.ui.theme.ThemeEmerald
import com.ahmed.voicerec.ui.theme.ThemeRed
import com.ahmed.voicerec.ui.theme.ThemeTextMuted
import com.ahmed.voicerec.ui.theme.ThemeTextPrimary
import com.ahmed.voicerec.ui.theme.ThemeTextSecondary
import java.util.Locale

@Composable
fun RecordScreen(
    prefs: Prefs,
    onNavigateToLibrary: () -> Unit,
    onNavigateToTelegram: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val isRecording by RecorderState.recording.collectAsState()
    val isPaused by RecorderState.silentPaused.collectAsState()
    val inCall by RecorderState.inCall.collectAsState()
    val callPaused by RecorderState.callPaused.collectAsState()
    val activeCallRec by RecorderState.activeCallRecording.collectAsState()
    val recordedMs by RecorderState.recordedMs.collectAsState()
    val audioLevel by RecorderState.level.collectAsState()
    val completedSegments by RecorderState.segments.collectAsState()
    val errorMessage by RecorderState.error.collectAsState()
    val pendingUploads by UploadState.pendingCount.collectAsState()
    val notificationsBlocked by RecorderState.notificationsBlocked.collectAsState()

    var askedOptionalPerms by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        RecorderState.notificationsBlocked.value = !areAppNotificationsEnabled(ctx)

        if (micGranted) {
            startRecording(ctx)
        } else {
            Toast.makeText(ctx, "يرجى منح صلاحية الميكروفون لبدء التسجيل", Toast.LENGTH_LONG).show()
        }
    }

    val isDisguised = remember { AppIconManager.isDisguised(ctx) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // شريط الحالة العلوي المدمج
        CardContainer(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (isRecording) ThemeRed.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // شارة التسجيل الحي
                StatusBadge(
                    text = when {
                        !isRecording -> "المسجل متوقف"
                        activeCallRec -> "تسجيل مكالمة نشطة"
                        callPaused || inCall -> "معلّق بسبب مكالمة"
                        isPaused -> "موقف مؤقتاً (سكوت)"
                        else -> "تسجيل جاري في الخلفية"
                    },
                    isActive = isRecording,
                    activeColor = if (isPaused || callPaused) ThemeAmber else ThemeRed
                )

                // شارة حالة سحابة تلجرام
                Row(
                    modifier = Modifier.clickable { onNavigateToTelegram() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (prefs.telegramToken.isNotBlank()) Icons.Default.CloudDone else Icons.Default.Cloud,
                        contentDescription = null,
                        tint = if (prefs.telegramToken.isNotBlank()) ThemeBlue else ThemeTextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (prefs.telegramToken.isNotBlank()) "تليجرام متصل" else "تليجرام غير مفعّل",
                        fontSize = 11.sp,
                        color = if (prefs.telegramToken.isNotBlank()) ThemeBlue else ThemeTextMuted,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // لوحة العداد الصوتي والطيف المتحرك (Hero Card)
        CardContainer(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            borderColor = if (isRecording) ThemeEmerald.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // العداد التنازلي/التصاعدي بالأرقام الأحادية
                Text(
                    text = formatTime(recordedMs),
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (isRecording) ThemeTextPrimary else ThemeTextMuted,
                    letterSpacing = 2.sp
                )

                // الطيف الصوتي التفاعلي
                LiveAudioVisualizer(
                    isRecording = isRecording,
                    isPaused = isPaused || callPaused,
                    audioLevel = audioLevel,
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                )

                // تفاصيل الحالة النصية
                Text(
                    text = when {
                        !isRecording -> "الميكروفون في وضع الاستعداد، اضغط لبدء الالتقاط"
                        activeCallRec -> "يتم تسجيل المكالمة عبر ميكروفون النظام"
                        callPaused || inCall -> "تم تعليق التسجيل مؤقتاً لوجود مكالمة هاتفية"
                        isPaused -> "تم كتم التسجيل مؤقتاً لعدم وجود صوت (توفير المساحة)"
                        else -> "يتم التقاط الصوت وتشفيره بصيغة MP3 وحفظه محلياً"
                    },
                    fontSize = 12.sp,
                    color = if (isRecording) ThemeEmerald else ThemeTextMuted,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // زر التسجيل التكتيكي في المنتصف
        PulseRecordingButton(
            isRecording = isRecording,
            onClick = {
                if (isRecording) {
                    stopRecording(ctx)
                } else {
                    val hasMic = ContextCompat.checkSelfPermission(
                        ctx,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED

                    val missingPerms = buildList {
                        if (!hasMic) add(Manifest.permission.RECORD_AUDIO)
                        if (!askedOptionalPerms) {
                            if (Build.VERSION.SDK_INT >= 33 &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            if (prefs.handleCalls &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED
                            ) {
                                add(Manifest.permission.READ_PHONE_STATE)
                            }
                        }
                    }

                    if (missingPerms.isEmpty()) {
                        startRecording(ctx)
                    } else {
                        askedOptionalPerms = true
                        permLauncher.launch(missingPerms.toTypedArray())
                    }
                }
            }
        )

        // شبكة المؤشرات والإحصائيات السريعة (Metrics Grid)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatBox(
                title = "الملفات المحفوظة",
                value = "$completedSegments",
                icon = Icons.Default.Audiotrack,
                iconTint = ThemeEmerald,
                modifier = Modifier.weight(1f).clickable { onNavigateToLibrary() }
            )

            MetricStatBox(
                title = "بانتظار الرفع",
                value = "$pendingUploads",
                icon = if (pendingUploads > 0) Icons.Default.Sync else Icons.Default.CloudDone,
                iconTint = if (pendingUploads > 0) ThemeAmber else ThemeBlue,
                modifier = Modifier.weight(1f).clickable { onNavigateToTelegram() }
            )
        }

        // شريط معلومات الجودة الحالية
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = ThemeTextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "جودة الترميز:",
                        fontSize = 11.sp,
                        color = ThemeTextMuted
                    )
                    Text(
                        text = "${prefs.bitrate} kbps • ${prefs.sampleRate / 1000} kHz",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ThemeTextPrimary
                    )
                }

                if (prefs.notesMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = ThemeAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "وضع الملاحظات مفعّل",
                            fontSize = 10.sp,
                            color = ThemeAmber,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // تنبيه حظر الإشعارات إذا كان النظام يقيد عمل الخدمة
        if (notificationsBlocked) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, ThemeAmber.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = ThemeAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "إشعارات الخدمة معطلة: قد يقوم النظام بإيقاف التسجيل في الخلفية لتوفير البطارية",
                            fontSize = 11.sp,
                            color = ThemeTextPrimary,
                            lineHeight = 15.sp
                        )
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                ctx.startActivity(intent)
                            }
                        }
                    ) {
                        Text("تفعيل", fontSize = 11.sp, color = ThemeEmerald, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // رسالة الخطأ إن وجدت
        errorMessage?.let { err ->
            Text(
                text = err,
                color = ThemeRed,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}

private fun startRecording(ctx: Context) {
    Prefs(ctx).desiredRecording = true
    runCatching {
        ContextCompat.startForegroundService(ctx, Intent(ctx, RecorderService::class.java))
    }.onFailure { e ->
        RecorderState.error.value = "تعذر بدء الخدمة: ${e.message}"
    }
}

private fun stopRecording(ctx: Context) {
    Prefs(ctx).desiredRecording = false
    runCatching {
        ctx.startService(Intent(ctx, RecorderService::class.java).setAction(RecorderService.ACTION_STOP))
    }
}

private fun formatTime(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}

