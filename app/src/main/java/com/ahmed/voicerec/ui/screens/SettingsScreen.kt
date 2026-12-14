package com.ahmed.voicerec.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ahmed.voicerec.AppIconManager
import com.ahmed.voicerec.Prefs
import com.ahmed.voicerec.ui.components.CardContainer
import com.ahmed.voicerec.ui.components.SectionHeader
import com.ahmed.voicerec.ui.components.SettingsDropdownRow
import com.ahmed.voicerec.ui.components.SettingsSwitchRow
import com.ahmed.voicerec.ui.theme.ThemeAmber
import com.ahmed.voicerec.ui.theme.ThemeBlue
import com.ahmed.voicerec.ui.theme.ThemeEmerald
import com.ahmed.voicerec.ui.theme.ThemeRed
import com.ahmed.voicerec.ui.theme.ThemeTextMuted
import com.ahmed.voicerec.ui.theme.ThemeTextPrimary
import com.ahmed.voicerec.ui.theme.ThemeTextSecondary

@Composable
fun SettingsScreen(
    prefs: Prefs,
    onEnterNotesMode: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var isNotesMode by remember { mutableStateOf(prefs.notesMode) }

    val phonePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(ctx, "سيتم كشف المكالمات تلقائياً عبر AudioManager", Toast.LENGTH_LONG).show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // قسم وضع الملاحظات التمويهي الذكي (Notes Mode)
        CardContainer(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (isNotesMode) ThemeAmber.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline
        ) {
            SectionHeader(
                title = "وضع الملاحظات التمويهي (Notes Mode)",
                subtitle = "الاسم والأيقونة مثبتة دائماً كـ Notes. عند تفعيل هذا الوضع يتحول التطبيق لتطبيق ملاحظات حقيقي.",
                icon = Icons.Default.Security,
                iconTint = ThemeAmber
            )

            Spacer(modifier = Modifier.height(10.dp))

            SettingsSwitchRow(
                title = "تفعيل وضع الملاحظات",
                description = "فتح التطبيق دائماً كدفتر ملاحظات متكامل لحماية الخصوصية",
                checked = isNotesMode,
                onCheckedChange = { active ->
                    isNotesMode = active
                    prefs.notesMode = active
                    val msg = if (active) "تم تفعيل وضع الملاحظات. للخروج اكتب «ملاحظة» واضغط Save" else "تم إيقاف وضع الملاحظات"
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                },
                icon = Icons.Default.Security,
                iconTint = ThemeAmber
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    prefs.notesMode = true
                    isNotesMode = true
                    onEnterNotesMode()
                },
                colors = ButtonDefaults.buttonColors(containerColor = ThemeAmber),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = androidx.compose.ui.graphics.Color.Black,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "الانتقال إلى واجهة الملاحظات الآن",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = androidx.compose.ui.graphics.Color.Black
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "آلية الخروج الذكي من وضع الملاحظات:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ThemeTextSecondary
                    )
                    Text(
                        text = "• عند فتح تطبيق الملاحظات، اكتب في العنوان أو المحتوى كلمة «ملاحظة» واضغط Save، وسيتم فوراً العودة للمسجل الصوتي.",
                        fontSize = 11.sp,
                        color = ThemeTextMuted,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "• كود لوحة الاتصال الاحتياطي: *#*#12345#*#*",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = ThemeEmerald
                    )
                }
            }
        }

        // قسم جودة وترميز الصوت (Audio Engine)
        CardContainer(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(
                title = "محرك وجودة الصوت (MP3 Engine)",
                subtitle = "توازن دقيق بين وضوح الصوت وحجم الملف المستهلك للذاكرة والرفع",
                icon = Icons.Default.GraphicEq,
                iconTint = ThemeEmerald
            )

            Spacer(modifier = Modifier.height(8.dp))

            SettingsDropdownRow(
                title = "معدل البت (Bitrate)",
                description = "32 kbps موصى به لكلام نقي بحجم بالغ الصغر",
                items = listOf(
                    16 to "16 kbps (حجم فائق الصغر)",
                    32 to "32 kbps (الوضع القياسي الموصى به)",
                    64 to "64 kbps (جودة عالية)",
                    128 to "128 kbps (جودة صوت استوديو)"
                ),
                selected = prefs.bitrate,
                onSelect = { prefs.bitrate = it }
            )

            SettingsDropdownRow(
                title = "تردد العينة (Sample Rate)",
                description = "16 kHz مثالي لكلام واضح مع استهلاك منخفض للمعالج والبطارية",
                items = listOf(
                    16000 to "16 kHz (موصى به للصوت البشري)",
                    22050 to "22.05 kHz (جودة متوسطة)",
                    44100 to "44.1 kHz (جودة CD عالية)"
                ),
                selected = prefs.sampleRate,
                onSelect = { prefs.sampleRate = it }
            )

            SettingsDropdownRow(
                title = "مصدر التقاط الصوت (Audio Source)",
                description = "اختر الميكروفون المناسب لجهازك لتفادي تشويش الرياح",
                items = listOf(
                    0 to "الميكروفون الأساسي (Default Mic)",
                    1 to "ميكروفون الكاميرا (Camcorder Mic)",
                    2 to "وضع تمييز الصوت البشري (Voice Recognition)"
                ),
                selected = prefs.audioSource,
                onSelect = { prefs.audioSource = it }
            )

            SettingsDropdownRow(
                title = "مدة تقسيم المقاطع التلقائية",
                description = "حفظ التسجيل الطويل في ملفات مجزأة لسهولة الرفع والاستماع",
                items = listOf(
                    5 to "كل 5 دقائق",
                    10 to "كل 10 دقائق (موصى به)",
                    15 to "كل 15 دقيقة",
                    30 to "كل 30 دقيقة",
                    60 to "كل ساعة كاملة"
                ),
                selected = prefs.segmentMinutes,
                onSelect = { prefs.segmentMinutes = it }
            )
        }

        // قسم كشف السكوت ومعالجة المكالمات (Smart Silence & Calls)
        CardContainer(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(
                title = "الذكاء الصوتي والمكالمات الهاتفية",
                subtitle = "إيقاف التسجيل أثناء السكوت والتعامل المرن مع المكالمات",
                icon = Icons.Default.Phone,
                iconTint = ThemeAmber
            )

            Spacer(modifier = Modifier.height(8.dp))

            SettingsSwitchRow(
                title = "تخطي السكوت التلقائي (Skip Silence)",
                description = "إيقاف التسجيل مؤقتاً عند انعدام الصوت لتوفير سعة التخزين والبطارية",
                checked = prefs.skipSilence,
                onCheckedChange = { prefs.skipSilence = it },
                icon = Icons.Default.VolumeOff,
                iconTint = ThemeEmerald
            )

            AnimatedVisibility(visible = prefs.skipSilence) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp)) {
                    SettingsDropdownRow(
                        title = "فترة الانتظار قبل كتم السكوت",
                        items = listOf(
                            5 to "بعد 5 ثوانٍ من الهدوء",
                            10 to "بعد 10 ثوانٍ (افتراضي)",
                            15 to "بعد 15 ثانية",
                            30 to "بعد 30 ثانية"
                        ),
                        selected = prefs.silenceSeconds,
                        onSelect = { prefs.silenceSeconds = it }
                    )
                }
            }

            SettingsSwitchRow(
                title = "التعامل الذكي مع المكالمات الهاتفية",
                description = "إدارة التسجيل بسلاسة عند ورود أو إجراء مكالمة",
                checked = prefs.handleCalls,
                onCheckedChange = { enabled ->
                    prefs.handleCalls = enabled
                    if (enabled && ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
                        phonePermLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                    }
                },
                icon = Icons.Default.Phone,
                iconTint = ThemeBlue
            )

            AnimatedVisibility(visible = prefs.handleCalls) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    SettingsDropdownRow(
                        title = "وضع التسجيل أثناء المكالمة",
                        items = listOf(
                            0 to "تعليق التسجيل مؤقتاً واستئنافه فور إنهاء المكالمة",
                            1 to "حفظ المكالمة في ملف منفصل عبر ميكروفون الهاتف"
                        ),
                        selected = prefs.callMode,
                        onSelect = { prefs.callMode = it }
                    )
                }
            }
        }

        // قسم استمرارية النظام وحماية الخدمة من الإغلاق
        CardContainer(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(
                title = "استمرارية الخدمة والبطارية (Reliability)",
                subtitle = "ضمان استمرار التسجيل والرفع في الخلفية حتى بعد إعادة تشغيل الهاتف",
                icon = Icons.Default.BatteryChargingFull,
                iconTint = ThemeEmerald
            )

            Spacer(modifier = Modifier.height(8.dp))

            SettingsSwitchRow(
                title = "استئناف التسجيل تلقائياً بعد إعادة التشغيل",
                description = "إذا كان التسجيل شغالاً وأُعيد تشغيل الهاتف، يستأنف تلقائياً",
                checked = prefs.resumeAfterBoot,
                onCheckedChange = { prefs.resumeAfterBoot = it },
                icon = Icons.Default.PowerSettingsNew,
                iconTint = ThemeEmerald
            )

            Spacer(modifier = Modifier.height(10.dp))

            // زر استثناء البطارية
            OutlinedButton(
                onClick = {
                    runCatching {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        ctx.startActivity(intent)
                    }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Icon(imageVector = Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("فتح إعدادات استثناء توفير البطارية", fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(modifier = Modifier.height(6.dp))

            // زر ضبط إشعارات النظام
            OutlinedButton(
                onClick = {
                    runCatching {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        ctx.startActivity(intent)
                    }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Icon(imageVector = Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("إعدادات إشعارات النظام وقنوات التنبيه", fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

