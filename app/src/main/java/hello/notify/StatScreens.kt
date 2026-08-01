package hello.notify

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ─────────────────────────────────────────────────────────────────────────────
// STATS SHEET
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsSheet(theme: AppThemeColors, onDismiss: () -> Unit) {
    val t = theme
    val ctx = LocalContext.current
    val dailyStats = remember { StatsHelper.computeDailyStats(ctx, 30) }
    val weeklyAvg = remember { StatsHelper.getWeeklyAverages(ctx) }
    val streak = remember { StatsHelper.getStreak(ctx) }
    val today = dailyStats.firstOrNull()
    val target1 = 10 * 3_600_000L
    val target2 = 8 * 3_600_000L

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {

            Text("\uD83D\uDCCA สถิติ", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
            Text("ย้อนหลัง 30 วัน", fontSize = 12.sp, color = t.textSecondary)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(t, bg = t.accent.copy(.12f), modifier = Modifier.weight(1f)) {
                    Text("\uD83D\uDD25", fontSize = 24.sp)
                    Text("Streak", fontSize = 11.sp, color = t.textSecondary)
                    Text("$streak วัน", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = t.accent)
                }
                StatCard(t, bg = t.accentTertiary.copy(.12f), modifier = Modifier.weight(1f)) {
                    Text("\u23F1\uFE0F", fontSize = 24.sp)
                    Text("เฉลี่ย/วัน", fontSize = 11.sp, color = t.textSecondary)
                    Text(formatMs(weeklyAvg.first), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = t.accentTertiary)
                }
            }

            if (today != null) {
                Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("\uD83D\uDCC5 วันนี้ ${today.date}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = t.textPrimary)
                        StatProgress("\uD83D\uDEF5 ตลอดวัน", today.timer1Ms, target1, t.textPrimary, t.accent, t)
                        StatProgress("\uD83C\uDFCD\uFE0F ชั่วโมงอิน", today.timer2Ms, target2, t.accent, t.accentTertiary, t)
                    }
                }
            }

            Text("\uD83D\uDCC8 7 วันล่าสุด", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = t.textPrimary)
            Surface(shape = RoundedCornerShape(12.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    dailyStats.take(7).forEachIndexed { i, stat ->
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stat.date.take(5), fontSize = 11.sp, color = t.textSecondary,
                                modifier = Modifier.width(36.dp))
                            Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                                .background(t.bgSurfaceHigh)) {
                                val pct = (stat.timer2Ms.toFloat() / target2.toFloat()).coerceIn(0f, 1f)
                                Box(Modifier.fillMaxHeight().fillMaxWidth(pct)
                                    .background(t.accent.copy(.7f)).clip(RoundedCornerShape(3.dp)))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(formatMs(stat.timer2Ms), fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold, color = t.textSecondary)
                        }
                        if (i < 6) HorizontalDivider(color = t.border.copy(.2f), thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 14.dp))
                    }
                }
            }
        }
    }
}


@Composable
fun StatCard(t: AppThemeColors, bg: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = bg, modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
fun StatProgress(label: String, current: Long, target: Long, labelColor: Color, barColor: Color, t: AppThemeColors) {
    val pct = (current.toFloat() / target.toFloat()).coerceIn(0f, 1f)
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.sp, color = labelColor)
            Text("${(pct * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = labelColor)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(t.bgSurfaceHigh)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(pct).background(barColor).clip(RoundedCornerShape(4.dp)))
        }
        Spacer(Modifier.height(2.dp))
        Text("${formatMs(current)} / ${formatMs(target)}", fontSize = 10.sp, color = t.textSecondary)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// MASTER TTS SETTINGS — ค่าเริ่มต้นสำหรับทุกการพูด
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterTtsSheet(theme: AppThemeColors, onDismiss: () -> Unit) {
    val t = theme
    val ctx = LocalContext.current
    var settings by remember { mutableStateOf(MasterTtsStore.load(ctx)) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {

            Text("🎛️ เสียงหลัก (Master TTS)", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
            Text("ค่าเริ่มต้นสำหรับทุกการพูด — ถ้าแอพ/zone เปิด \"ใช้ค่าปรับแต่งเอง\" จะใช้ค่าของมันแทน",
                fontSize = 12.sp, color = t.textSecondary)

            Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("ความเร็ว", fontSize = 14.sp, color = t.textSecondary, modifier = Modifier.width(70.dp))
                        Slider(value = settings.speechRate, onValueChange = { settings = settings.copy(speechRate = it) },
                            valueRange = 0.5f..2.0f, steps = 14,
                            colors = SliderDefaults.colors(activeTickColor = t.accent, inactiveTickColor = t.border),
                            modifier = Modifier.weight(1f))
                        Text("%.1fx".format(settings.speechRate), fontSize = 12.sp, color = t.textPrimary, modifier = Modifier.width(40.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("ความดัง", fontSize = 14.sp, color = t.textSecondary, modifier = Modifier.width(70.dp))
                        Slider(value = settings.volume, onValueChange = { settings = settings.copy(volume = it) },
                            valueRange = 0f..1f, steps = 10,
                            colors = SliderDefaults.colors(activeTickColor = t.accent, inactiveTickColor = t.border),
                            modifier = Modifier.weight(1f))
                        Text("%.0f%%".format(settings.volume * 100), fontSize = 12.sp, color = t.textPrimary, modifier = Modifier.width(40.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("สูง/ต่ำ", fontSize = 14.sp, color = t.textSecondary, modifier = Modifier.width(70.dp))
                        Slider(value = settings.pitch, onValueChange = { settings = settings.copy(pitch = it) },
                            valueRange = 0.5f..2.0f, steps = 14,
                            colors = SliderDefaults.colors(activeTickColor = t.accent, inactiveTickColor = t.border),
                            modifier = Modifier.weight(1f))
                        Text("%.1f".format(settings.pitch), fontSize = 12.sp, color = t.textPrimary, modifier = Modifier.width(40.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("เสียง Ding ก่อนพูด", fontSize = 14.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                        Switch(checked = settings.dingBeforeSpeak,
                            onCheckedChange = { settings = settings.copy(dingBeforeSpeak = it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ใช้ค่าปรับแต่งเอง", fontSize = 14.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                        Switch(checked = settings.enableCustomTts,
                            onCheckedChange = { settings = settings.copy(enableCustomTts = it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = t.accent,
                modifier = Modifier.fillMaxWidth().clickable {
                    MasterTtsStore.save(ctx, settings)
                    onDismiss()
                }
            ) {
                Text(
                    "บันทึก",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(16.dp),
                    textAlign = TextAlign.Center
                )
            }
            
        }
    }
}
