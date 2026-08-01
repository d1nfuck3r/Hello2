package hello.notify

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleSheet(theme: AppThemeColors, onDismiss: () -> Unit) {
    val t = theme
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val days = remember { mutableStateListOf(
        DaySchedule(dayOfWeek = 1), DaySchedule(dayOfWeek = 2), DaySchedule(dayOfWeek = 3),
        DaySchedule(dayOfWeek = 4), DaySchedule(dayOfWeek = 5), DaySchedule(dayOfWeek = 6),
        DaySchedule(dayOfWeek = 7)
    ) }
    var selectedDay by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.DAY_OF_WEEK).let {
        if (it == Calendar.SUNDAY) 7 else it - 1
    })}

    LaunchedEffect(Unit) {
        val saved = ScheduleStore.load(ctx)
        saved.forEach { s ->
            val idx = days.indexOfFirst { it.dayOfWeek == s.dayOfWeek }
            if (idx >= 0) days[idx] = s
        }
    }

    val current = days[selectedDay - 1]
    var sStartH by remember { mutableIntStateOf(current.startMinute / 60) }
    var sStartM by remember { mutableIntStateOf(current.startMinute % 60) }
    var sEndH by remember { mutableIntStateOf(current.endMinute / 60) }
    var sEndM by remember { mutableIntStateOf(current.endMinute % 60) }
    var pauseStartH by remember { mutableIntStateOf((current.pauseStart ?: 0) / 60) }
    var pauseStartM by remember { mutableIntStateOf((current.pauseStart ?: 0) % 60) }
    var pauseEndH by remember { mutableIntStateOf((current.pauseEnd ?: 0) / 60) }
    var pauseEndM by remember { mutableIntStateOf((current.pauseEnd ?: 0) % 60) }
    var hasPause by remember { mutableStateOf(current.pauseStart != null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("จ" to 1, "อ" to 2, "พ" to 3, "พฤ" to 4, "ศ" to 5, "ส" to 6, "อา" to 7).forEach { (label, dow) ->
                    val isSel = selectedDay == dow
                    Surface(shape = RoundedCornerShape(12.dp),
                        color = if (isSel) t.accent else t.bgSurfaceAlt,
                        modifier = Modifier.weight(1f).clickable { selectedDay = dow }) {
                        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = if (isSel) Color.White else t.textSecondary,
                            modifier = Modifier.padding(vertical = 12.dp),
                            textAlign = TextAlign.Center)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("เปิดใช้งานวันนี้", fontSize = 14.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                Switch(checked = current.enabled,
                    onCheckedChange = { days[selectedDay - 1] = current.copy(enabled = it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
            }

            Text("⏰ เวลาทำงาน", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = t.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TimeSpinner("시", sStartH, 0..23, t) { sStartH = it }
                Text(":", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = t.textSecondary)
                TimeSpinner("น", sStartM, 0..59, t) { sStartM = it; if (sStartM % 5 != 0) sStartM = sStartM / 5 * 5 }
                Spacer(Modifier.width(12.dp))
                Text("ถึง", fontSize = 13.sp, color = t.textSecondary)
                TimeSpinner("시", sEndH, 0..23, t) { sEndH = it }
                Text(":", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = t.textSecondary)
                TimeSpinner("น", sEndM, 0..59, t) { sEndM = it; if (sEndM % 5 != 0) sEndM = sEndM / 5 * 5 }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("🛑 พักกลางวัน", fontSize = 14.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                Switch(checked = hasPause,
                    onCheckedChange = { hasPause = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
            }

            if (hasPause) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TimeSpinner("시", pauseStartH, 0..23, t) { pauseStartH = it }
                    Text("ถึง", fontSize = 13.sp, color = t.textSecondary)
                    TimeSpinner("시", pauseEndH, 0..23, t) { pauseEndH = it }
                }
            }

            Spacer(Modifier.height(12.dp))
            val startMin = sStartH * 60 + sStartM
            val endMin = sEndH * 60 + sEndM
            val pStart = if (hasPause) pauseStartH * 60 + pauseStartM else null
            val pEnd = if (hasPause) pauseEndH * 60 + pauseEndM else null
            val updated = current.copy(startMinute = startMin, endMinute = endMin, pauseStart = pStart, pauseEnd = pEnd)
            days[selectedDay - 1] = updated

            Surface(shape = RoundedCornerShape(16.dp), color = t.accent,
                modifier = Modifier.fillMaxWidth().clickable {
                    ScheduleStore.save(ctx, days.toList())
                    Toast.makeText(ctx, "✅ บันทึกเวลางานแล้ว", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }) {
                Text("บันทึก", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.padding(16.dp), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun TimeSpinner(label: String, value: Int, range: IntRange, t: AppThemeColors, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = t.accent.copy(.15f),
            modifier = Modifier.size(28.dp).clickable { onChange((value + 1).coerceIn(range)) }) {
            Box(contentAlignment = Alignment.Center) { Text("▲", fontSize = 12.sp, color = t.accent) }
        }
        Spacer(Modifier.height(4.dp))
        Text("%02d".format(value), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 10.sp, color = t.textSecondary)
        Spacer(Modifier.height(4.dp))
        Surface(shape = CircleShape, color = t.accent.copy(.15f),
            modifier = Modifier.size(28.dp).clickable { onChange((value - 1).coerceIn(range)) }) {
            Box(contentAlignment = Alignment.Center) { Text("▼", fontSize = 12.sp, color = t.accent) }
        }
    }
}
