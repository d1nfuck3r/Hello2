package hello.notify

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hello.notify.AppThemeColors
import hello.notify.BlacklistStore
import hello.notify.LogStore
import hello.notify.LogEntry
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextFieldDefaults

// ─── shared helpers from NotifyScreen ───

@Composable
fun MenuToggleButton(label: String, selected: Boolean, t: AppThemeColors, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        shape    = RoundedCornerShape(12.dp),
        color    = if (selected) t.accent else Color.Transparent,
        modifier = modifier.clickable { onClick() }
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else t.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
    }
}

@Composable
fun MenuActionRow(icon: String, label: String, theme: AppThemeColors, onClick: () -> Unit) {
    val t = theme
    Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 16.sp)
            Spacer(Modifier.width(12.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
        }
    }
}

@Composable
fun rememberRandomGradient(id: String, c1: Color, c2: Color, alpha: Float): Brush {
    return remember(id) {
        val colors = listOf(c1.copy(alpha), c2.copy(alpha * .85f))
        val colorsRev = listOf(c2.copy(alpha * .85f), c1.copy(alpha))
        val colorsMid = listOf(c1.copy(alpha), c2.copy(alpha * .70f), c1.copy(alpha * .80f))
        when (id.hashCode().mod(8).let { if (it < 0) it + 8 else it }) {
            0 -> Brush.linearGradient(colors,    // top-left → bottom-right (เดิม)
                    Offset.Zero, Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY))
            1 -> Brush.linearGradient(colors,    // top-right → bottom-left
                    Offset(Float.POSITIVE_INFINITY, 0f), Offset(0f, Float.POSITIVE_INFINITY))
            2 -> Brush.linearGradient(colors,    // top → bottom
                    Offset(0f, 0f), Offset(0f, Float.POSITIVE_INFINITY))
            3 -> Brush.linearGradient(colors,    // left → right
                    Offset(0f, 0f), Offset(Float.POSITIVE_INFINITY, 0f))
            4 -> Brush.linearGradient(colorsRev, // bottom-left → top-right
                    Offset(0f, Float.POSITIVE_INFINITY), Offset(Float.POSITIVE_INFINITY, 0f))
            5 -> Brush.radialGradient(colors)    // radial กลาง
            6 -> Brush.radialGradient(colorsRev, // radial จากมุม top-left
                    center = Offset(0f, 0f), radius = Float.POSITIVE_INFINITY)
            else -> Brush.linearGradient(colorsMid, // 3 สี diagonal
                    Offset.Zero, Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// MENU PANEL SHEET
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuPanelSheet(
    theme: AppThemeColors,
    gridMode: Boolean,
    nlsEnabled: Boolean,
    onGridMode: (Boolean) -> Unit,
    onRestartTts: () -> Unit,
    onOpenPermission: () -> Unit,
    onOpenLog: () -> Unit,
    onOpenBlacklist: () -> Unit,
    onOpenGeoMap: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onStats: () -> Unit,
    onTtsSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = theme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(
            modifier            = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("เมนู", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)

            // View mode toggle
            Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(8.dp)) {
                    MenuToggleButton("รายการ", !gridMode, t, Modifier.weight(1f)) { onGridMode(false) }
                    MenuToggleButton("ตาราง", gridMode, t, Modifier.weight(1f)) { onGridMode(true) }
                }
            }

            // Restart TTS
            MenuActionRow(
                icon = "🗺️", label = "Map นับเวลามังกร", theme = t,
                onClick = onOpenGeoMap
            )
            
            MenuActionRow(
                icon = "🔄", label = "RESTART", theme = t,
                onClick = { onRestartTts(); onDismiss() }
            )

            MenuActionRow(
                icon = "🧾", label = "Log", theme = t,
                onClick = onOpenLog
            )

            MenuActionRow(
                icon = "🚫", label = "BLACKLIST คำ", theme = t,
                onClick = onOpenBlacklist
            )

            MenuActionRow(
                icon = "📤", label = "Export Data", theme = t,
                onClick = onExport
            )

            MenuActionRow(
                icon = "📥", label = "Import Data", theme = t,
                onClick = onImport
            )

            MenuActionRow(
                icon = "📊", label = "สถิติ", theme = t,
                onClick = onStats
            )

            MenuActionRow(
                icon = "🎛️", label = "เสียงหลัก (Master TTS)", theme = t,
                onClick = onTtsSettings
            )

            // Permission shortcut (only if not granted)
            if (!nlsEnabled) {
                MenuActionRow(
                    icon = "🔔", label = "เปิดสิทธิ์ Notification Access", theme = t,
                    onClick = { onOpenPermission(); onDismiss() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogPanelSheet(
    logs: List<String>,
    theme: AppThemeColors,
    onClear: () -> Unit,
    onReinit: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = theme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Log", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                    Text("${logs.size} รายการ", fontSize = 12.sp, color = t.textSecondary)
                }
                TextButton(onClick = onReinit) {
                    Text("🔄 RESTART", color = t.accent)
                }
                TextButton(onClick = onClear, enabled = logs.isNotEmpty()) {
                    Text("ล้าง", color = if (logs.isNotEmpty()) t.accent else t.textSecondary.copy(.45f))
                }
            }

            Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                if (logs.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(180.dp).padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("ยังไม่มี log", fontSize = 13.sp, color = t.textSecondary)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(logs) { line ->
                            Text(
                                text = line,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                color = t.textPrimary,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                            HorizontalDivider(color = t.borderVariant.copy(.35f), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlacklistSheet(theme: AppThemeColors, context: Context, onDismiss: () -> Unit) {
    val t = theme
    var words by remember { mutableStateOf(BlacklistStore.load(context)) }
    var input by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("🚫 BLACKLIST คำ", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                    Text("ข้อความที่มีคำเหล่านี้จะไม่ถูกพูด", fontSize = 12.sp, color = t.textSecondary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = input, onValueChange = { input = it },
                    placeholder = { Text("พิมพ์คำที่ต้องการบล็อก", fontSize = 13.sp) },
                    singleLine = true, modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = t.accent, unfocusedBorderColor = t.border,
                        focusedTextColor = t.textPrimary, unfocusedTextColor = t.textPrimary))
                Surface(shape = RoundedCornerShape(12.dp), color = t.accent,
                    modifier = Modifier.clickable {
                        val w = input.trim()
                        if (w.isNotEmpty() && !words.contains(w)) {
                            words = words + w; BlacklistStore.save(context, words); input = ""
                        }
                    }) {
                    Text("เพิ่ม", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                }
            }
            if (words.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                    Text("ยังไม่มีคำใน BLACKLIST", fontSize = 13.sp, color = t.textSecondary)
                }
            } else {
                Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        itemsIndexed(words) { i, word ->
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("🚫", fontSize = 14.sp)
                                Spacer(Modifier.width(10.dp))
                                Text(word, fontSize = 14.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    words = words.toMutableList().also { it.removeAt(i) }
                                    BlacklistStore.save(context, words)
                                }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Delete, null, tint = t.textSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (i < words.lastIndex) HorizontalDivider(color = t.border.copy(.3f), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}