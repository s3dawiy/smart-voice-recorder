package com.ahmed.voicerec.ui.screens

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.core.content.FileProvider
import com.ahmed.voicerec.Prefs
import com.ahmed.voicerec.RecorderService
import com.ahmed.voicerec.RecorderState
import com.ahmed.voicerec.UploadState
import com.ahmed.voicerec.UploadWorker
import com.ahmed.voicerec.ui.components.AudioScrubberWave
import com.ahmed.voicerec.ui.components.CardContainer
import com.ahmed.voicerec.ui.theme.ThemeAmber
import com.ahmed.voicerec.ui.theme.ThemeBlue
import com.ahmed.voicerec.ui.theme.ThemeDarkBorder
import com.ahmed.voicerec.ui.theme.ThemeDarkSurface
import com.ahmed.voicerec.ui.theme.ThemeDarkSurfaceElevated
import com.ahmed.voicerec.ui.theme.ThemeEmerald
import com.ahmed.voicerec.ui.theme.ThemeRed
import com.ahmed.voicerec.ui.theme.ThemeTextMuted
import com.ahmed.voicerec.ui.theme.ThemeTextPrimary
import com.ahmed.voicerec.ui.theme.ThemeTextSecondary
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SortMode {
    NEWEST, OLDEST, LARGEST
}

@Composable
fun LibraryScreen(
    prefs: Prefs,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var listRefreshTrigger by remember { mutableIntStateOf(0) }
    val segmentsCount by RecorderState.segments.collectAsState()
    val isRecordingActive by RecorderState.recording.collectAsState()
    val filesVersion by RecorderState.filesVersion.collectAsState()
    val pendingUploads by UploadState.pendingCount.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(SortMode.NEWEST) }
    var fileToDelete by remember { mutableStateOf<File?>(null) }

    // مشغل الصوت المدمج
    var activeFilePath by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaybackPaused by remember { mutableStateOf(false) }
    var playbackPositionMs by remember { mutableIntStateOf(0) }
    var playbackDurationMs by remember { mutableIntStateOf(0) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { mediaPlayer?.release() }
        }
    }

    LaunchedEffect(Unit) {
        RecorderService.recoverOrphanedSegments(ctx)
        UploadWorker.refreshPendingCount(ctx)
    }

    // تحديث مؤشر وقت التشغيل الدوري
    LaunchedEffect(activeFilePath, isPlaybackPaused) {
        if (activeFilePath != null && !isPlaybackPaused) {
            while (true) {
                val mp = mediaPlayer
                if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
                    playbackPositionMs = mp.currentPosition
                    playbackDurationMs = mp.duration
                }
                delay(200L)
            }
        }
    }

    fun stopAudioPlayback() {
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        activeFilePath = null
        isPlaybackPaused = false
        playbackPositionMs = 0
        playbackDurationMs = 0
    }

    fun startAudioPlayback(targetFile: File) {
        stopAudioPlayback()
        if (!targetFile.exists()) {
            listRefreshTrigger++
            return
        }
        try {
            val mp = MediaPlayer().apply {
                setDataSource(targetFile.absolutePath)
                prepare()
                setOnCompletionListener { stopAudioPlayback() }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && playbackSpeed != 1.0f) {
                    runCatching { playbackParams = playbackParams.setSpeed(playbackSpeed) }
                }
                start()
            }
            mediaPlayer = mp
            activeFilePath = targetFile.absolutePath
            isPlaybackPaused = false
            playbackPositionMs = 0
            playbackDurationMs = mp.duration
        } catch (e: Exception) {
            Toast.makeText(ctx, "تعذر تشغيل الملف الصوتي: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        if (isPlaybackPaused) {
            mp.start()
            isPlaybackPaused = false
        } else {
            mp.pause()
            isPlaybackPaused = true
        }
    }

    fun seekRelative(offsetMs: Int) {
        val mp = mediaPlayer ?: return
        val total = if (playbackDurationMs > 0) playbackDurationMs else mp.duration
        val target = (mp.currentPosition + offsetMs).coerceIn(0, total)
        mp.seekTo(target)
        playbackPositionMs = target
    }

    fun cyclePlaybackSpeed() {
        val mp = mediaPlayer ?: return
        val nextSpeed = when (playbackSpeed) {
            1.0f -> 1.25f
            1.25f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        playbackSpeed = nextSpeed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching { mp.playbackParams = mp.playbackParams.setSpeed(nextSpeed) }
        }
    }

    // جلب وفرز الملفات الحقيقية
    val rawFiles = remember(listRefreshTrigger, segmentsCount, isRecordingActive, filesVersion, pendingUploads) {
        RecorderService.dir(ctx).listFiles { f ->
            f.isFile && f.extension.equals("mp3", ignoreCase = true) && !f.name.endsWith(".part") && f.length() > 0L
        } ?: emptyArray()
    }

    val filteredFiles = remember(rawFiles, searchQuery, sortMode) {
        val filtered = if (searchQuery.isBlank()) {
            rawFiles.toList()
        } else {
            rawFiles.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
        }

        when (sortMode) {
            SortMode.NEWEST -> filtered.sortedByDescending { it.lastModified() }
            SortMode.OLDEST -> filtered.sortedBy { it.lastModified() }
            SortMode.LARGEST -> filtered.sortedByDescending { it.length() }
        }
    }

    val totalSizeMb = remember(rawFiles) {
        val totalBytes = rawFiles.sumOf { it.length() }
        String.format(Locale.US, "%.1f", totalBytes / (1024f * 1024f))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // رأس الشاشة مع خيار الرفع المعلق
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "مكتبة التسجيلات",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = ThemeTextPrimary
                )
                Text(
                    text = "${rawFiles.size} تسجيل • $totalSizeMb ميجابايت",
                    fontSize = 11.sp,
                    color = ThemeTextMuted
                )
            }

            if (pendingUploads > 0) {
                OutlinedButton(
                    onClick = {
                        UploadWorker.retryAllPending(ctx)
                        Toast.makeText(ctx, "جاري رفع الملفات المعلقة إلى تليجرام...", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ThemeAmber),
                    border = BorderStroke(1.dp, ThemeAmber.copy(alpha = 0.5f)),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(imageVector = Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "رفع $pendingUploads معلق", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // حقل البحث الذكي
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("بحث في التسجيلات بالاسم أو التاريخ...", fontSize = 12.sp, color = ThemeTextMuted) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = ThemeTextMuted,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(imageVector = Icons.Default.Clear, contentDescription = "مسح", tint = ThemeTextMuted, modifier = Modifier.size(16.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedBorderColor = ThemeEmerald,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        )

        // شرائح الفرز والتصفية السريعة
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = sortMode == SortMode.NEWEST,
                    onClick = { sortMode = SortMode.NEWEST },
                    label = { Text("الأحدث أولاً", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ThemeEmerald.copy(alpha = 0.15f),
                        selectedLabelColor = ThemeEmerald
                    ),
                    shape = RoundedCornerShape(16.dp)
                )
            }
            item {
                FilterChip(
                    selected = sortMode == SortMode.OLDEST,
                    onClick = { sortMode = SortMode.OLDEST },
                    label = { Text("الأقدم أولاً", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ThemeEmerald.copy(alpha = 0.15f),
                        selectedLabelColor = ThemeEmerald
                    ),
                    shape = RoundedCornerShape(16.dp)
                )
            }
            item {
                FilterChip(
                    selected = sortMode == SortMode.LARGEST,
                    onClick = { sortMode = SortMode.LARGEST },
                    label = { Text("الأكبر حجماً", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ThemeEmerald.copy(alpha = 0.15f),
                        selectedLabelColor = ThemeEmerald
                    ),
                    shape = RoundedCornerShape(16.dp)
                )
            }
        }

        // قائمة التسجيلات أو الحالة الفارغة
        if (filteredFiles.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Audiotrack,
                            contentDescription = null,
                            tint = ThemeTextMuted,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = if (searchQuery.isNotBlank()) "لم يتم العثور على نتائج تطابق '$searchQuery'" else "لا توجد أي تسجيلات صوتية بعد",
                        fontSize = 13.sp,
                        color = ThemeTextSecondary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "التسجيلات المكتملة ستظهر هنا مرتبة تلقائياً",
                        fontSize = 11.sp,
                        color = ThemeTextMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredFiles, key = { it.name }) { file ->
                    val isCurrentPlaying = activeFilePath == file.absolutePath
                    val isUploaded = UploadWorker.isFileUploaded(ctx, file.name)
                    val formattedDate = SimpleDateFormat("yyyy/MM/dd • hh:mm a", Locale.getDefault()).format(Date(file.lastModified()))
                    val sizeKb = file.length() / 1024

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCurrentPlaying) ThemeDarkSurfaceElevated else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isCurrentPlaying) ThemeEmerald else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            // عنوان التسجيل والحالة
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
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isCurrentPlaying) ThemeEmerald.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isCurrentPlaying) Icons.Default.Audiotrack else Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = if (isCurrentPlaying) ThemeEmerald else ThemeTextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Column {
                                        Text(
                                            text = file.nameWithoutExtension,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = ThemeTextPrimary
                                        )
                                        Text(
                                            text = "$formattedDate  •  ${sizeKb} KB",
                                            fontSize = 11.sp,
                                            color = ThemeTextMuted
                                        )
                                    }
                                }

                                if (isUploaded) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = ThemeEmerald.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, ThemeEmerald.copy(alpha = 0.3f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CloudDone,
                                                contentDescription = null,
                                                tint = ThemeEmerald,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "مرفوع",
                                                fontSize = 10.sp,
                                                color = ThemeEmerald,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // وحدة التحكم بالمشغل الصوتي المدمج عند تشغيل هذا الملف
                            AnimatedVisibility(
                                visible = isCurrentPlaying,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp)
                                ) {
                                    // شريط تتبع الموجة الصوتية التفاعلي
                                    val progressFraction = if (playbackDurationMs > 0) {
                                        (playbackPositionMs.toFloat() / playbackDurationMs).coerceIn(0f, 1f)
                                    } else 0f

                                    AudioScrubberWave(
                                        progress = progressFraction,
                                        onSeek = { ratio ->
                                            if (playbackDurationMs > 0) {
                                                val target = (ratio * playbackDurationMs).toInt()
                                                mediaPlayer?.seekTo(target)
                                                playbackPositionMs = target
                                            }
                                        },
                                        height = 32.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    // الوقت الحالي والوقت المتبقي
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(formatMs(playbackPositionMs), fontSize = 10.sp, color = ThemeEmerald, fontFamily = FontFamily.Monospace)
                                        Text(formatMs(playbackDurationMs), fontSize = 10.sp, color = ThemeTextMuted, fontFamily = FontFamily.Monospace)
                                    }

                                    // أزرار التحكم بالمشغل (10 ثوان تقديم وتأخير، تشغيل، سرعة)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { seekRelative(-10000) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Replay10,
                                                contentDescription = "تأخير 10 ثوان",
                                                tint = ThemeTextSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        FilledIconButton(
                                            onClick = { togglePlayPause() },
                                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = ThemeEmerald),
                                            modifier = Modifier.size(42.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isPlaybackPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                                contentDescription = if (isPlaybackPaused) "تشغيل" else "إيقاف مؤقت",
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = { seekRelative(10000) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Forward10,
                                                contentDescription = "تقديم 10 ثوان",
                                                tint = ThemeTextSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        OutlinedButton(
                                            onClick = { cyclePlaybackSpeed() },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, ThemeEmerald.copy(alpha = 0.5f)),
                                            modifier = Modifier.height(30.dp)
                                        ) {
                                            Text(
                                                text = "${playbackSpeed}x",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = ThemeEmerald
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // أزرار العمليات (تشغيل / إيقاف، مشاركة، حذف)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (isCurrentPlaying) stopAudioPlayback() else startAudioPlayback(file)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isCurrentPlaying) ThemeRed.copy(alpha = 0.85f) else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (isCurrentPlaying) Color.White else ThemeTextPrimary
                                    ),
                                    modifier = Modifier.weight(1f).height(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isCurrentPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isCurrentPlaying) "إيقاف المشغل" else "استماع",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                OutlinedButton(
                                    onClick = { shareAudioFile(ctx, file) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(36.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ThemeTextSecondary)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = "مشاركة الملف",
                                        modifier = Modifier.size(15.dp)
                                    )
                                }

                                OutlinedButton(
                                    onClick = { fileToDelete = file },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(36.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ThemeRed)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "حذف الملف",
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // حوار تأكيد الحذف الآمن
    fileToDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            title = {
                Text(
                    text = "حذف التسجيل الصوتي؟",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = ThemeTextPrimary
                )
            },
            text = {
                Text(
                    text = "هل أنت متأكد من رغبتك في حذف '${f.name}' نهائياً من الذاكرة المحلية؟ لا يمكن التراجع عن هذا الإجراء.",
                    fontSize = 12.sp,
                    color = ThemeTextSecondary,
                    lineHeight = 17.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (activeFilePath == f.absolutePath) stopAudioPlayback()
                        f.delete()
                        UploadWorker.onFileDeleted(ctx, f.name)
                        fileToDelete = null
                        listRefreshTrigger++
                        Toast.makeText(ctx, "تم حذف الملف بنجاح", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ThemeRed)
                ) {
                    Text("حذف نهائي", fontSize = 11.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { fileToDelete = null }) {
                    Text("إلغاء", fontSize = 11.sp, color = ThemeTextMuted)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp)
        )
    }
}

private fun shareAudioFile(ctx: Context, file: File) {
    if (!file.exists()) {
        Toast.makeText(ctx, "الملف غير موجود", Toast.LENGTH_SHORT).show()
        RecorderState.notifyFilesChanged()
        return
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "audio/mpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(sendIntent, "مشاركة التسجيل الصوتي").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun formatMs(ms: Int): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}
