package com.ahmed.voicerec.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.voicerec.Prefs
import com.ahmed.voicerec.ui.theme.ThemeAmber
import com.ahmed.voicerec.ui.theme.ThemeBlue
import com.ahmed.voicerec.ui.theme.ThemeDarkBorder
import com.ahmed.voicerec.ui.theme.ThemeDarkSurface
import com.ahmed.voicerec.ui.theme.ThemeDarkSurfaceElevated
import com.ahmed.voicerec.ui.theme.ThemeEmerald
import com.ahmed.voicerec.ui.theme.ThemeObsidian
import com.ahmed.voicerec.ui.theme.ThemeRed
import com.ahmed.voicerec.ui.theme.ThemeTextMuted
import com.ahmed.voicerec.ui.theme.ThemeTextPrimary
import com.ahmed.voicerec.ui.theme.ThemeTextSecondary
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class NoteModel(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val colorIndex: Int = 0
)

val NoteColors = listOf(
    Color(0xFF1E293B) to Color(0xFF334155), // Slate
    Color(0xFF232B1E) to Color(0xFF384A2E), // Subtle Olive Green
    Color(0xFF2B2519) to Color(0xFF4A3E26), // Warm Amber/Gold
    Color(0xFF182538) to Color(0xFF293F5E), // Ocean Blue
    Color(0xFF2B1C2E) to Color(0xFF4C3052)  // Deep Plum
)

object NotesRepository {
    private const val PREF_NAME = "notes_database"
    private const val KEY_DATA = "saved_notes_json"

    fun loadNotes(ctx: Context): List<NoteModel> {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val jsonStr = sp.getString(KEY_DATA, null) ?: return getSampleNotes()
        return try {
            val array = JSONArray(jsonStr)
            val list = mutableListOf<NoteModel>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    NoteModel(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", ""),
                        content = obj.optString("content", ""),
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        colorIndex = obj.optInt("colorIndex", 0)
                    )
                )
            }
            if (list.isEmpty()) getSampleNotes() else list
        } catch (e: Exception) {
            getSampleNotes()
        }
    }

    fun saveNotes(ctx: Context, notes: List<NoteModel>) {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val array = JSONArray()
        notes.forEach { note ->
            val obj = JSONObject().apply {
                put("id", note.id)
                put("title", note.title)
                put("content", note.content)
                put("timestamp", note.timestamp)
                put("colorIndex", note.colorIndex)
            }
            array.put(obj)
        }
        sp.edit().putString(KEY_DATA, array.toString()).apply()
    }

    private fun getSampleNotes(): List<NoteModel> = listOf(
        NoteModel(
            title = "قائمة المهام الأسبوعية",
            content = "• مراجعة التقارير الشهرية\n• تنظيم ملفات العمل والمجلدات\n• شراء المستلزمات المكتبية\n• تسليم مسودة المشروع",
            colorIndex = 1
        ),
        NoteModel(
            title = "أفكار مشاريع قادمة",
            content = "تطوير أدوات ذكية لتسهيل تنظيم الوقت والملاحظات الشخصية بدعم الذكاء الاصطناعي والمزامنة السحابية الفورية.",
            colorIndex = 2
        ),
        NoteModel(
            title = "ملاحظات سريعة ومصادر",
            content = "متابعة مقالات تقنية في تصميم واجهات المستخدم، ومقارنة أفضل ممارسات تجربة المستخدم على الهواتف الحديثة.",
            colorIndex = 3
        )
    )
}

/**
 * شاشة تطبيق الملاحظات الحقيقية (Notes Mode).
 * عند كتابة «ملاحظة» والضغط على Save يتم تلقائياً إنهاء وضع التمويه والرجوع للمسجل الصوتي.
 */
@Composable
fun NotesScreen(
    prefs: Prefs,
    onExitNotesMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val notes = remember { mutableStateListOf<NoteModel>() }
    var searchQuery by remember { mutableStateOf("") }
    var isEditorOpen by remember { mutableStateOf(false) }
    var noteToEdit by remember { mutableStateOf<NoteModel?>(null) }

    LaunchedEffect(Unit) {
        notes.clear()
        notes.addAll(NotesRepository.loadNotes(ctx))
    }

    val filteredNotes = remember(notes, searchQuery) {
        if (searchQuery.isBlank()) {
            notes.sortedByDescending { it.timestamp }
        } else {
            notes.filter {
                it.title.contains(searchQuery.trim(), ignoreCase = true) ||
                    it.content.contains(searchQuery.trim(), ignoreCase = true)
            }.sortedByDescending { it.timestamp }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThemeObsidian)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // شريط العنوان العلوي (Notes Header)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ThemeAmber.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notes,
                            contentDescription = null,
                            tint = ThemeAmber,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Notes",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = ThemeTextPrimary
                        )
                        Text(
                            text = "${notes.size} ملاحظات محفوظة",
                            fontSize = 11.sp,
                            color = ThemeTextMuted
                        )
                    }
                }
            }

            // حقل البحث التفاعلي في الملاحظات
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("بحث في الملاحظات...", fontSize = 12.sp, color = ThemeTextMuted) },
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
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "مسح",
                                tint = ThemeTextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ThemeDarkSurface,
                    unfocusedContainerColor = ThemeDarkSurface,
                    focusedBorderColor = ThemeAmber,
                    unfocusedBorderColor = ThemeDarkBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            )

            // قائمة الملاحظات أو الحالة الفارغة
            if (filteredNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(ThemeDarkSurfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                tint = ThemeTextMuted,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = if (searchQuery.isNotBlank()) "لا توجد نتائج تطابق بحثك" else "لا توجد أي ملاحظات بعد",
                            fontSize = 13.sp,
                            color = ThemeTextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "اضغط على زر (+) بالأسفل لإضافة ملاحظة جديدة",
                            fontSize = 11.sp,
                            color = ThemeTextMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        val (cardBg, cardBorder) = NoteColors.getOrElse(note.colorIndex) { NoteColors[0] }
                        val formattedDate = SimpleDateFormat("d MMM • hh:mm a", Locale.getDefault())
                            .format(Date(note.timestamp))

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    noteToEdit = note
                                    isEditorOpen = true
                                },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            border = BorderStroke(1.dp, cardBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (note.title.isNotBlank()) {
                                    Text(
                                        text = note.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ThemeTextPrimary
                                    )
                                }
                                if (note.content.isNotBlank()) {
                                    Text(
                                        text = note.content,
                                        fontSize = 12.sp,
                                        color = ThemeTextSecondary,
                                        maxLines = 4,
                                        lineHeight = 17.sp
                                    )
                                }
                                Text(
                                    text = formattedDate,
                                    fontSize = 10.sp,
                                    color = ThemeTextMuted,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // زر إضافة ملاحظة عائم (Floating Action Button) مع دوران أنيق
        FloatingActionButton(
            onClick = {
                noteToEdit = null
                isEditorOpen = true
            },
            containerColor = ThemeAmber,
            contentColor = Color.Black,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "ملاحظة جديدة",
                modifier = Modifier.size(26.dp)
            )
        }

        // محرر الملاحظات العصري المنبثق (Note Editor Sheet)
        AnimatedVisibility(
            visible = isEditorOpen,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) + fadeOut()
        ) {
            NoteEditorDialog(
                initialNote = noteToEdit,
                onDismiss = { isEditorOpen = false },
                onSave = { title, content, colorIdx ->
                    val checkTitle = title.trim()
                    val checkContent = content.trim()

                    // التحقق من الكلمة السرية «ملاحظة» (أو «ملاحظه») للخروج من وضع التمويه
                    val isSecretTrigger = checkTitle.equals("ملاحظة", ignoreCase = true) ||
                        checkTitle.equals("ملاحظه", ignoreCase = true) ||
                        checkContent.equals("ملاحظة", ignoreCase = true) ||
                        checkContent.equals("ملاحظه", ignoreCase = true) ||
                        checkTitle.contains("ملاحظة") ||
                        checkTitle.contains("ملاحظه") ||
                        checkContent.contains("ملاحظة") ||
                        checkContent.contains("ملاحظه")

                    if (isSecretTrigger) {
                        // تفعيل الخروج الذكي الفوري من وضع الملاحظات
                        isEditorOpen = false
                        prefs.notesMode = false
                        prefs.disguiseAppIcon = false
                        onExitNotesMode()
                    } else {
                        // حفظ الملاحظة العادية في قاعدة البيانات
                        if (noteToEdit != null) {
                            val updated = noteToEdit!!.copy(
                                title = title,
                                content = content,
                                timestamp = System.currentTimeMillis(),
                                colorIndex = colorIdx
                            )
                            val idx = notes.indexOfFirst { it.id == updated.id }
                            if (idx != -1) {
                                notes[idx] = updated
                            }
                        } else {
                            if (title.isNotBlank() || content.isNotBlank()) {
                                val newNote = NoteModel(
                                    title = title,
                                    content = content,
                                    colorIndex = colorIdx
                                )
                                notes.add(0, newNote)
                            }
                        }
                        NotesRepository.saveNotes(ctx, notes)
                        isEditorOpen = false
                        Toast.makeText(ctx, "تم حفظ الملاحظة", Toast.LENGTH_SHORT).show()
                    }
                },
                onDelete = {
                    if (noteToEdit != null) {
                        notes.removeAll { it.id == noteToEdit!!.id }
                        NotesRepository.saveNotes(ctx, notes)
                        isEditorOpen = false
                        Toast.makeText(ctx, "تم حذف الملاحظة", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

@Composable
fun NoteEditorDialog(
    initialNote: NoteModel?,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String, colorIdx: Int) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember { mutableStateOf(initialNote?.title.orEmpty()) }
    var content by remember { mutableStateOf(initialNote?.content.orEmpty()) }
    var selectedColorIdx by remember { mutableIntStateOf(initialNote?.colorIndex ?: 0) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(ThemeObsidian),
        color = ThemeObsidian
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // شريط إجراءات المحرر العلوي
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "رجوع",
                        tint = ThemeTextPrimary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (initialNote != null) {
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "حذف الملاحظة",
                                tint = ThemeRed,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // زر Save الأساسي المطلوب
                    Button(
                        onClick = { onSave(title, content, selectedColorIdx) },
                        colors = ButtonDefaults.buttonColors(containerColor = ThemeAmber),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Save",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                    }
                }
            }

            // لوحة اختيار لون البطاقة
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(NoteColors.indices.toList()) { idx ->
                    val (fillColor, borderColor) = NoteColors[idx]
                    val isSelected = selectedColorIdx == idx
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(fillColor)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) ThemeAmber else borderColor,
                                shape = CircleShape
                            )
                            .clickable { selectedColorIdx = idx },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ThemeAmber)
                            )
                        }
                    }
                }
            }

            // حقل عنوان الملاحظة
            TextField(
                value = title,
                onValueChange = { title = it },
                placeholder = {
                    Text(
                        text = "العنوان",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = ThemeTextMuted
                    )
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = ThemeTextPrimary,
                    unfocusedTextColor = ThemeTextPrimary
                ),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // حقل محتوى الملاحظة
            TextField(
                value = content,
                onValueChange = { content = it },
                placeholder = {
                    Text(
                        text = "اكتب ملاحظتك هنا...",
                        fontSize = 14.sp,
                        color = ThemeTextMuted
                    )
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = ThemeTextPrimary,
                    unfocusedTextColor = ThemeTextPrimary
                ),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 14.sp,
                    lineHeight = 22.sp
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

