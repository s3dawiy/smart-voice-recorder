package com.ahmed.voicerec

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ahmed.voicerec.ui.screens.LibraryScreen
import com.ahmed.voicerec.ui.screens.NotesScreen
import com.ahmed.voicerec.ui.screens.RecordScreen
import com.ahmed.voicerec.ui.screens.SettingsScreen
import com.ahmed.voicerec.ui.screens.TelegramScreen
import com.ahmed.voicerec.ui.theme.SmartRecorderTheme
import com.ahmed.voicerec.ui.theme.ThemeAmber
import com.ahmed.voicerec.ui.theme.ThemeBlue
import com.ahmed.voicerec.ui.theme.ThemeEmerald
import com.ahmed.voicerec.ui.theme.ThemeRed
import com.ahmed.voicerec.ui.theme.ThemeTextMuted
import com.ahmed.voicerec.ui.theme.ThemeTextPrimary

object AppIconManager {
    fun setDisguised(ctx: Context, disguise: Boolean) {
        val appCtx = ctx.applicationContext
        val prefs = Prefs(appCtx)
        prefs.disguiseAppIcon = disguise
    }

    fun isDisguised(ctx: Context): Boolean {
        val appCtx = ctx.applicationContext
        return Prefs(appCtx).disguiseAppIcon
    }

    fun syncWithPrefs(ctx: Context) {}
}

class SecretCodeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != "android.provider.Telephony.SECRET_CODE" && action != "android.intent.action.SECRET_CODE") {
            return
        }
        val host = intent.data?.host.orEmpty()
        val prefs = Prefs(context)
        prefs.notesMode = false

        if (host == "54321") {
            AppIconManager.setDisguised(context, false)
            Toast.makeText(context, "تم الخروج من وضع الملاحظات والعودة للمسجل", Toast.LENGTH_LONG).show()
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("opened_by_secret_code", true)
        }
        val started = runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)

        if (!started) {
            ensureChannel(context)
            val pi = PendingIntent.getActivity(
                context,
                99,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val n = NotificationCompat.Builder(context, "alerts")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Notes")
                .setContentText("اضغط لفتح التطبيق")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            if (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            ) {
                runCatching { NotificationManagerCompat.from(context).notify(9901, n) }
            }
        }
    }
}

class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext
        val prefs = Prefs(appCtx)

        AppIconManager.syncWithPrefs(appCtx)
        RecorderService.recoverOrphanedSegments(appCtx)
        UploadWorker.retryAllPending(appCtx)

        when (action) {
            NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED,
            NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED -> {
                RecorderState.notificationsBlocked.value = !areAppNotificationsEnabled(appCtx)
                if (prefs.desiredRecording) {
                    runCatching {
                        val svcIntent = Intent(appCtx, RecorderService::class.java)
                            .setAction(RecorderService.ACTION_RESUME_IF_DESIRED)
                        ContextCompat.startForegroundService(appCtx, svcIntent)
                    }
                }
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.LOCKED_BOOT_COMPLETED",
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            "android.intent.action.REBOOT" -> {
                if (prefs.desiredRecording && prefs.resumeAfterBoot) {
                    if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        val svcIntent = Intent(appCtx, RecorderService::class.java)
                            .setAction(RecorderService.ACTION_RESUME_IF_DESIRED)
                        val started = runCatching {
                            ContextCompat.startForegroundService(appCtx, svcIntent)
                            true
                        }.getOrDefault(false)

                        if (!started) {
                            // إذا فرض نظام أندرويد 14+ قيود بدء الخدمة في الخلفية، يتم إطلاق النشاط بالخلفية لضمان الاستئناف الفوري
                            runCatching {
                                val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    putExtra("auto_resume_recording", true)
                                }
                                appCtx.startActivity(launchIntent)
                            }
                        }
                    } else {
                        prefs.desiredRecording = false
                    }
                }
            }
        }
    }
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        AppIconManager.syncWithPrefs(this)
        RecorderService.recoverOrphanedSegments(this)
        UploadWorker.refreshPendingCount(this)
        TelegramManager.ensurePolling(this)

        // التحقق من استئناف التسجيل التلقائي بعد إعادة التشغيل
        if (prefs.desiredRecording && !RecorderState.recording.value) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                runCatching {
                    val svcIntent = Intent(this, RecorderService::class.java)
                        .setAction(RecorderService.ACTION_RESUME_IF_DESIRED)
                    ContextCompat.startForegroundService(this, svcIntent)
                }
            }
        }

        setContent {
            SmartRecorderTheme(darkTheme = true) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MainScreenContainer(this@MainActivity)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        RecorderState.notificationsBlocked.value = !areAppNotificationsEnabled(this)
        RecorderService.recoverOrphanedSegments(this)
        UploadWorker.refreshPendingCount(this)
        RecorderState.notifyFilesChanged()
        TelegramManager.ensurePolling(this)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreenContainer(ctx: Context) {
    val prefs = remember { Prefs(ctx) }
    var isNotesModeActive by remember { mutableStateOf(prefs.notesMode) }
    var currentTabIndex by remember { mutableIntStateOf(0) }
    val isRecording by RecorderState.recording.collectAsState()

    Crossfade(
        targetState = isNotesModeActive,
        label = "notesModeTransition"
    ) { inNotesMode ->
        if (inNotesMode) {
            NotesScreen(
                prefs = prefs,
                onExitNotesMode = {
                    prefs.notesMode = false
                    isNotesModeActive = false
                }
            )
        } else {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isRecording) {
                                    Icon(
                                        imageVector = Icons.Default.FiberManualRecord,
                                        contentDescription = null,
                                        tint = ThemeRed,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Text(
                                    text = "Notes",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ThemeTextPrimary
                                )
                                Text(
                                    text = "• المسجل الذكي",
                                    fontSize = 11.sp,
                                    color = ThemeTextMuted,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = ThemeTextPrimary
                        )
                    )
                },
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp
                    ) {
                        val navItems = listOf(
                            NavigationTabItem(0, "التسجيل", Icons.Default.Mic),
                            NavigationTabItem(1, "المكتبة", Icons.Default.Folder),
                            NavigationTabItem(2, "تليجرام", Icons.Default.Cloud),
                            NavigationTabItem(3, "الإعدادات", Icons.Default.Settings)
                        )

                        navItems.forEach { item ->
                            val isSelected = currentTabIndex == item.index
                            val itemTint = when {
                                item.index == 0 && isRecording -> ThemeRed
                                isSelected -> ThemeEmerald
                                else -> ThemeTextMuted
                            }

                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { currentTabIndex = item.index },
                                label = {
                                    Text(
                                        text = item.title,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = itemTint
                                    )
                                },
                                icon = {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.title,
                                        tint = itemTint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = if (item.index == 0 && isRecording) ThemeRed.copy(alpha = 0.15f) else ThemeEmerald.copy(alpha = 0.12f),
                                    selectedIconColor = itemTint,
                                    selectedTextColor = itemTint,
                                    unselectedIconColor = ThemeTextMuted,
                                    unselectedTextColor = ThemeTextMuted
                                )
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Surface(
                    modifier = Modifier
                        .padding(innerPadding)
                        .fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Crossfade(
                        targetState = currentTabIndex,
                        label = "screenCrossfade"
                    ) { tab ->
                        when (tab) {
                            0 -> RecordScreen(
                                prefs = prefs,
                                onNavigateToLibrary = { currentTabIndex = 1 },
                                onNavigateToTelegram = { currentTabIndex = 2 }
                            )
                            1 -> LibraryScreen(prefs = prefs)
                            2 -> TelegramScreen(prefs = prefs)
                            else -> SettingsScreen(
                                prefs = prefs,
                                onEnterNotesMode = {
                                    prefs.notesMode = true
                                    isNotesModeActive = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class NavigationTabItem(
    val index: Int,
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)
