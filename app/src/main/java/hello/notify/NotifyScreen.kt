package hello.notify

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ─────────────────────────────────────────────────────────────────────────────
// APP COLOR PALETTE
// ─────────────────────────────────────────────────────────────────────────────
private val appPalettes = mapOf(
    "jp.naver.line.android"            to Pair(Color(0xFF00B900), Color(0xFF00E676)),
    "asuk.com.android.app"            to Pair(Color(0xFFB00020), Color(0xFFD93025)),
    "th.co.truemoney.wallet"           to Pair(Color(0xFFFF6D00), Color(0xFFFFAB40)),
    "com.linecorp.lineman.driver"      to Pair(Color(0xFF00B900), Color(0xFF69F0AE)),
    "com.kasikorn.retail.mbanking.wap" to Pair(Color(0xFF00897B), Color(0xFF4DB6AC)),
    "com.scb.phone"                   to Pair(Color(0xFF6A1B9A), Color(0xFFAB47BC)),
    "com.facebook.orca"               to Pair(Color(0xFF6A1B9A), Color(0xFFAB47BC)),
    "com.facebook.katana"             to Pair(Color(0xFF2643CA), Color(0xFF8E9CDF)),
    "com.krungsriauto.superapp.go"     to Pair(Color(0xFFF8D541), Color(0xFFFF5722))
)

private fun packageToGradient(pkg: String): Pair<Color, Color> {
    appPalettes[pkg]?.let { return it }
    val hue  = (pkg.hashCode().and(0x7FFFFFFF) % 360).toFloat()
    val hue2 = (hue + 35f) % 360f
    return Pair(
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue,  0.65f, 0.75f))),
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue2, 0.45f, 0.92f)))
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// MAIN SCREEN
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun NotifyScreen() {
    val t       = LocalTheme.current
    val context = LocalContext.current

    var rules      by remember { mutableStateOf(RuleStore.load(context)) }
    var nlsEnabled by remember { mutableStateOf(isNLSEnabled(context)) }
    var editRule   by remember { mutableStateOf<UserRule?>(null) }
    var showEdit   by remember { mutableStateOf(false) }
    var deleteRule by remember { mutableStateOf<UserRule?>(null) }
    var gridMode   by remember { mutableStateOf(
        context.getSharedPreferences("ui_prefs", android.content.Context.MODE_PRIVATE)
            .getBoolean("grid_mode", false)
    ) }
    var showMenu   by remember { mutableStateOf(false) }
    var showLogPanel  by remember { mutableStateOf(false) }
    var showBlacklist by remember { mutableStateOf(false) }
    var showGeoMap    by remember { mutableStateOf(false) }
    var showStats     by remember { mutableStateOf(false) }
    var showTtsSettings by remember { mutableStateOf(false) }
    var removingIds by remember { mutableStateOf(setOf<String>()) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    var fabVisible by remember { mutableStateOf(true) }
    val logs = remember { mutableStateListOf<String>() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val logTimeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let {
            try {
                val json = RuleStore.exportJson(context)
                context.contentResolver.openOutputStream(it, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { w ->
                    w.write(json)
                    w.flush()
                }
                Toast.makeText(context, "json=${json.length}", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Export ไม่สำเร็จ: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                val json = context.contentResolver.openInputStream(it)?.use { s -> s.readBytes().toString(Charsets.UTF_8) } ?: ""
                RuleStore.importJson(context, json)
                rules = RuleStore.load(context)
                Toast.makeText(context, "Import สำเร็จ", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Import ไม่สำเร็จ: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        RuleStore.seedIfEmpty(context)
        rules = RuleStore.load(context)
        val svc = Intent(context, TTSForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(svc)
        else context.startService(svc)
        while (true) { nlsEnabled = isNLSEnabled(context); delay(1000) }
    }

    DisposableEffect(Unit) {
        LogBus.onLog = { msg ->
            mainHandler.post {
                logs.add(0, "${logTimeFormat.format(Date())}  $msg")
                while (logs.size > 120) logs.removeAt(logs.lastIndex)
            }
        }
        onDispose { LogBus.onLog = null }
    }

    LaunchedEffect(gridMode) {
        context.getSharedPreferences("ui_prefs", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("grid_mode", gridMode).apply()
        fabVisible = true
        if (gridMode) {
            var lastIndex = gridState.firstVisibleItemIndex
            var lastOffset = gridState.firstVisibleItemScrollOffset
            snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
                .collectLatest { (index, offset) ->
                    val movedForward = index > lastIndex || (index == lastIndex && offset > lastOffset)
                    val movedBackward = index < lastIndex || (index == lastIndex && offset < lastOffset)
                    if (movedForward) fabVisible = false
                    else if (movedBackward || (index == 0 && offset == 0)) fabVisible = true
                    lastIndex = index
                    lastOffset = offset
                }
        } else {
            var lastIndex = listState.firstVisibleItemIndex
            var lastOffset = listState.firstVisibleItemScrollOffset
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .collectLatest { (index, offset) ->
                    val movedForward = index > lastIndex || (index == lastIndex && offset > lastOffset)
                    val movedBackward = index < lastIndex || (index == lastIndex && offset < lastOffset)
                    if (movedForward) fabVisible = false
                    else if (movedBackward || (index == 0 && offset == 0)) fabVisible = true
                    lastIndex = index
                    lastOffset = offset
                }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(t.bgPrimary)) {
        Spacer(modifier = Modifier.fillMaxSize().drawBehind {
            val w = size.width; val h = size.height
            drawCircle(Brush.radialGradient(listOf(t.accent.copy(.10f), Color.Transparent),
                center = Offset(w * .85f, h * .08f), radius = w * .65f))
            drawCircle(Brush.radialGradient(listOf(t.accentAlt.copy(.07f), Color.Transparent),
                center = Offset(w * .10f, h * .75f), radius = w * .55f))
        })

        Column(modifier = Modifier.fillMaxSize()) {

            // ── Top bar
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Hello Notify", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)                    
                // ── Status
                Surface(shape = RoundedCornerShape(20.dp), color = t.bgSurface.copy(.80f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 2.dp)) {
                    Row(modifier = Modifier.padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape)
                            .background(if (nlsEnabled) Color(0xFF22C55E) else Color(0xFFEF4444)))
                        Spacer(Modifier.width(8.dp))
                        Text(if (nlsEnabled) "Ready" else "Not Ready!",
                            fontSize = 13.sp,
                            color = if (nlsEnabled) Color(0xFF22C55E) else Color(0xFFEF4444))
                    }
                }
            
                }
                IconButton(onClick = { gridMode = !gridMode },
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(t.bgSurface)) {
                    Icon(if (gridMode) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                        null, tint = t.accent, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { showGeoMap = true },
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(t.bgSurface)) {
                    Icon(Icons.Rounded.Map, null, tint = t.accent, modifier = Modifier.size(20.dp))
                }
                if (!nlsEnabled) {
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = t.accent),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) { Text("สิทธิ์", fontSize = 13.sp, color = Color.White) }
                }
            }            

            // ── Timer bar ──────────────────────────────────────────────────
            run {
                var t1 by remember { mutableStateOf(GeofenceService.TimerBus.lastTimer1) }
                var t2 by remember { mutableStateOf(GeofenceService.TimerBus.lastTimer2) }
                val cpDate = remember { TimerCheckpointStore.today(context) }
                val cp = remember { TimerCheckpointStore.load(context) }

                LaunchedEffect(Unit) {
                    GeofenceService.TimerBus.onUpdate = { tt1, tt2, _, _ -> t1 = tt1; t2 = tt2 }
                }

                val display1 = if (t1 > 0) t1 else cp?.takeIf { it.date == cpDate }?.timer1Ms ?: 0L
                val display2 = if (t2 > 0) t2 else cp?.takeIf { it.date == cpDate }?.timer2Ms ?: 0L
                val hasTimer = GeofenceService.isRunning || display1 > 0 || display2 > 0

                if (hasTimer) {
                    Surface(color = t.bgSurface, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("🛵 ตลอดวัน", fontSize = 12.sp, color = t.textSecondary)
                                Text(formatMs(display1), fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                            }
                            Box(Modifier.width(1.dp).height(28.dp).background(t.border))
                            Column {
                                Text("🏍️ ชั่วโมงอิน", fontSize = 12.sp, color = t.textSecondary)
                                Text(formatMs(display2), fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold, color = t.accent)
                            }
                            Spacer(Modifier.weight(1f))
                            // status text
                            val (statusText, statusColor) = when {
                                GeofenceService.isRunning && !GeofenceService.isPaused && GeofenceService.TimerBus.lastInZone ->
                                    "ใน Zone" to Color(0xFF22C55E)
                                GeofenceService.isRunning && !GeofenceService.isPaused ->
                                    "นอก Zone" to Color(0xFFEF4444)
                                GeofenceService.isRunning && GeofenceService.isPaused ->
                                    "พักกินข้าว" to Color(0xFFF59E0B)
                                else -> "เลิกงาน" to Color(0xFF94A3B8)
                            }
                            Surface(shape = RoundedCornerShape(30.dp), color = statusColor.copy(.12f)) {
                                Text(statusText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                                    color = statusColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                    }
                }
            }

            // ── Rules header
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("รายการแอพ", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    color = t.textPrimary, modifier = Modifier.weight(1f))
                Text("${rules.size} แอพ", fontSize = 11.sp, color = t.textSecondary)
            }

            // ── Rules
            if (gridMode) {
                LazyVerticalGrid(
                    columns               = GridCells.Fixed(2),
                    modifier              = Modifier.weight(1f),
                    state                 = gridState,
                    contentPadding        = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement   = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(rules, key = { _, r -> r.id }) { index, rule ->
                        AnimatedCardSlot(
                            index     = index,
                            removing  = rule.id in removingIds,
                            onRemoved = {
                                RuleStore.delete(context, rule.id)
                                rules = RuleStore.load(context)
                                removingIds = removingIds - rule.id
                            }
                        ) {
                            GridRuleCard(rule = rule, theme = t,
                                onToggle = { RuleStore.toggle(context, rule.id); rules = RuleStore.load(context) },
                                onEdit   = { editRule = rule; showEdit = true },
                                onDelete = { deleteRule = rule })
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier            = Modifier.weight(1f),
                    state               = listState,
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(rules, key = { _, r -> r.id }) { index, rule ->
                        AnimatedCardSlot(
                            index     = index,
                            removing  = rule.id in removingIds,
                            onRemoved = {
                                RuleStore.delete(context, rule.id)
                                rules = RuleStore.load(context)
                                removingIds = removingIds - rule.id
                            }
                        ) {
                            ListRuleCard(rule = rule, theme = t,
                                onToggle = { RuleStore.toggle(context, rule.id); rules = RuleStore.load(context) },
                                onEdit   = { editRule = rule; showEdit = true },
                                onDelete = { deleteRule = rule })
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = fabVisible,
            enter = fadeIn() + scaleIn(initialScale = .85f) + slideInVertically { it / 4 },
            exit = fadeOut() + scaleOut(targetScale = .85f) + slideOutVertically { it / 4 },
            modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding()
                .padding(start = 20.dp, bottom = 24.dp)
        ) {
            FloatingActionButton(
                onClick = { showMenu = true },
                containerColor = t.bgSurface,
                contentColor = t.accent,
                shape = CircleShape,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp)
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = "เมนู")
            }
        }

        AnimatedVisibility(
            visible = fabVisible,
            enter = fadeIn() + scaleIn(initialScale = .85f) + slideInVertically { it / 4 },
            exit = fadeOut() + scaleOut(targetScale = .85f) + slideOutVertically { it / 4 },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                .padding(end = 20.dp, bottom = 24.dp)
        ) {
            FloatingActionButton(
                onClick = { editRule = null; showEdit = true },
                containerColor = t.accent,
                contentColor = Color.White,
                shape = CircleShape,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "เพิ่ม")
            }
        }
    }

    if (showEdit) {
        EditRuleSheet(existing = editRule, theme = t,
            onSave    = { rule -> RuleStore.upsert(context, rule); rules = RuleStore.load(context); showEdit = false },
            onDismiss = { showEdit = false })
    }

    deleteRule?.let { r ->
        AlertDialog(
            onDismissRequest = { deleteRule = null },
            title            = { Text(r.appName, color = t.textPrimary) },
            text             = { Text("ต้องการลบใช่มั้ย?", color = t.textSecondary) },
            confirmButton    = {
                TextButton(onClick = {
                    removingIds = removingIds + r.id
                    deleteRule = null
                }) { Text("ลบ", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton    = { TextButton(onClick = { deleteRule = null }) { Text("ยกเลิก", color = t.textSecondary) } },
            containerColor   = t.bgSurface
        )
    }

    if (showGeoMap) {
        ZoneMapScreen(theme = t, onBack = { showGeoMap = false })
        return
    }

    if (showMenu) {
        MenuPanelSheet(
            theme       = t,
            gridMode    = gridMode,
            nlsEnabled  = nlsEnabled,
            onGridMode  = { gridMode = it },
            onRestartTts = { TTSForegroundService.reinit(context) },
            onOpenPermission = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            onOpenLog = {
                showMenu = false
                showLogPanel = true
            },
            onOpenBlacklist = {
                showMenu = false
                showBlacklist = true
            },
            onOpenGeoMap = {
                showMenu = false
                showGeoMap = true
            },
            onExport = {
                showMenu = false
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                exportLauncher.launch("hello_notify_$stamp.json")
            },
            onImport = {
                showMenu = false
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onStats = {
                showMenu = false
                showStats = true
            },
            onTtsSettings = {
                showMenu = false
                showTtsSettings = true
            },
            onDismiss   = { showMenu = false }
        )
    }

    if (showBlacklist) {
        BlacklistSheet(theme = t, context = context, onDismiss = { showBlacklist = false })
    }

    if (showLogPanel) {
        LogPanelSheet(
            logs = logs,
            theme = t,
            onClear = { logs.clear() },
            onReinit = {
                showLogPanel = false
                TTSForegroundService.reinit(context)
                Toast.makeText(context, "🔄 กำลัง Reinit TTS...", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showLogPanel = false }
        )
    }

    if (showStats) {
        StatsSheet(theme = t, onDismiss = { showStats = false })
    }

    if (showTtsSettings) {
        MasterTtsSheet(theme = t, onDismiss = { showTtsSettings = false })
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ANIMATED CARD SLOT — entrance stagger + mac-style "sucked away" removal
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun AnimatedCardSlot(
    index: Int,
    removing: Boolean,
    onRemoved: () -> Unit,
    content: @Composable () -> Unit
) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index * 35L)
        entered = true
    }

    val scale by animateFloatAsState(
        targetValue   = when { removing -> 0f; entered -> 1f; else -> 0.85f },
        animationSpec = if (removing) tween(260, easing = FastOutSlowInEasing)
                        else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "cardScale"
    )
    val alpha by animateFloatAsState(
        targetValue   = if (removing) 0f else if (entered) 1f else 0f,
        animationSpec = tween(if (removing) 200 else 280),
        label = "cardAlpha"
    )

    LaunchedEffect(removing) {
        if (removing) {
            delay(240)
            onRemoved()
        }
    }

    Box(modifier = Modifier.scale(scale).alpha(alpha)) { content() }
}

// ─────────────────────────────────────────────────────────────────────────────
// MENU PANEL SHEET — left FAB panel
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuPanelSheetStubUnused() { }

// ─────────────────────────────────────────────────────────────────────────────
// LOG PANEL SHEET
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun gradientBrush(id: String, c1: Color, c2: Color, alpha: Float): Brush {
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
// LIST CARD
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun ListRuleCard(
    rule: UserRule, theme: AppThemeColors,
    onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit
) {
    val t = theme
    val (c1, c2) = packageToGradient(rule.appPackage)
    val alpha = if (rule.enabled) 1f else 0.38f

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue   = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "pressScale"
    )

    val brush = rememberRandomGradient(rule.id, c1, c2, alpha)

    Box(modifier = Modifier.fillMaxWidth()
        .scale(pressScale)
        .clip(RoundedCornerShape(24.dp))
        .background(brush)
        .clickable(interactionSource = interactionSource, indication = null) { onEdit() }
    ) {
        Box(Modifier.size(75.dp).align(Alignment.TopEnd).offset(x = 24.dp, y = (-24).dp)
            .background(Brush.radialGradient(listOf(Color.White.copy(.15f), Color.Transparent)), CircleShape))

        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = rememberAppIconBitmap(rule.appPackage)
                Box(Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(.22f)),
                    contentAlignment = Alignment.Center) {
                    if (icon != null) {
                        Image(bitmap = icon, contentDescription = null,
                            modifier = Modifier.size(32.dp).clip(CircleShape))
                    } else {
                        Text(rule.appName.firstOrNull()?.uppercase() ?: "?", fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold, color = Color.White)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(rule.appName.ifEmpty { rule.appPackage }, fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rule.appPackage, fontSize = 10.sp, color = Color.White.copy(.66f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Switch(checked = rule.enabled, onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor   = c1, checkedTrackColor   = Color.White.copy(.9f),
                        uncheckedThumbColor = Color.White.copy(.6f), uncheckedTrackColor = Color.White.copy(.2f)
                    ))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    Surface(shape = RoundedCornerShape(999.dp), color = Color.White.copy(.18f)) {
                        Text(
                            if (rule.enabled) "เปิดใช้งาน" else "ปิดใช้งาน",
                            fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(999.dp), color = Color.White.copy(.14f)) {
                        Text(
                            "${rule.triggers.size} แจ้งเตือน${if (rule.triggers.size != 1) "+" else ""}",
                            fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                        )
                    }
                }
                Surface(shape = CircleShape, color = Color.White.copy(.14f)) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Edit, null, tint = Color.White.copy(.88f), modifier = Modifier.size(15.dp))
                    }
                }
                Spacer(Modifier.width(6.dp))
                Surface(shape = CircleShape, color = Color.White.copy(.14f)) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Delete, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rule.triggers.take(1).forEach { trig ->
                    Surface(shape = RoundedCornerShape(14.dp), color = Color.White.copy(.14f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = RoundedCornerShape(10.dp), color = Color.White.copy(.16f)) {
                                Text(
                                    trig.keyword,
                                    fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                trig.template,
                                fontSize = 11.sp, color = Color.White.copy(.90f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (rule.triggers.size > 1) {
                    Surface(shape = RoundedCornerShape(999.dp), color = Color.White.copy(.14f)) {
                        Text("+${rule.triggers.size - 1} อื่นๆ", fontSize = 10.sp, color = Color.White.copy(.70f),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp))
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GRID CARD
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun GridRuleCard(
    rule: UserRule, theme: AppThemeColors,
    onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit
) {
    val (c1, c2) = packageToGradient(rule.appPackage)
    val alpha = if (rule.enabled) 1f else 0.38f

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue   = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "pressScaleGrid"
    )

    val brush = rememberRandomGradient(rule.id, c1, c2, alpha)

    Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)
        .scale(pressScale)
        .clip(RoundedCornerShape(20.dp))
        .background(brush)
        .clickable(interactionSource = interactionSource, indication = null) { onEdit() }
    ) {
        Box(Modifier.size(80.dp).align(Alignment.TopEnd).offset(x = 20.dp, y = (-20).dp)
            .background(Brush.radialGradient(listOf(Color.White.copy(.15f), Color.Transparent)), CircleShape))

        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = rememberAppIconBitmap(rule.appPackage)
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(.22f)),
                        contentAlignment = Alignment.Center) {
                        if (icon != null) {
                            Image(bitmap = icon, contentDescription = null,
                                modifier = Modifier.size(22.dp).clip(CircleShape))
                        } else {
                            Text(rule.appName.firstOrNull()?.uppercase() ?: "?", fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold, color = Color.White)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Switch(checked = rule.enabled, onCheckedChange = { onToggle() },
                        modifier = Modifier.scaleModifier(0.75f),
                        colors   = SwitchDefaults.colors(
                            checkedThumbColor   = c1, checkedTrackColor   = Color.White.copy(.9f),
                            uncheckedThumbColor = Color.White.copy(.6f), uncheckedTrackColor = Color.White.copy(.2f)
                        ))
                }

                Text(rule.appName.ifEmpty { rule.appPackage }, fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(rule.appPackage,
                    fontSize = 9.sp, color = Color.White.copy(.62f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Surface(shape = RoundedCornerShape(999.dp), color = Color.White.copy(.16f)) {
                        Text(
                            if (rule.enabled) "เปิด" else "ปิด",
                            fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = RoundedCornerShape(999.dp), color = Color.White.copy(.12f)) {
                        Text(
                            "${rule.triggers.size} แจ้งเตือน${if (rule.triggers.size != 1) "+" else ""}",
                            fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(.92f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(shape = CircleShape, color = Color.White.copy(.10f)) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Rounded.Edit, null, tint = Color.White.copy(.88f), modifier = Modifier.size(10.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Surface(shape = CircleShape, color = Color.White.copy(.10f)) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Rounded.Delete, null, tint = Color.White, modifier = Modifier.size(10.dp))
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rule.triggers.take(2).forEach { trig ->
                        Surface(shape = RoundedCornerShape(12.dp), color = Color.White.copy(.14f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(shape = RoundedCornerShape(8.dp), color = Color.White.copy(.15f)) {
                                    Text(
                                        trig.keyword,
                                        fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    trig.template,
                                    fontSize = 9.sp, color = Color.White.copy(.88f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    if (rule.triggers.size > 2) {
                        Text("+${rule.triggers.size - 2} อื่นๆ", fontSize = 9.sp, color = Color.White.copy(.62f))
                    }
                }
            }
            
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// EDIT SHEET
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditRuleSheet(
    existing: UserRule?, theme: AppThemeColors,
    onSave: (UserRule) -> Unit, onDismiss: () -> Unit
) {
    val t = theme
    var pkg      by remember { mutableStateOf(existing?.appPackage ?: "") }
    var name     by remember { mutableStateOf(existing?.appName    ?: "") }
    var triggers by remember { mutableStateOf(
        existing?.triggers?.toMutableList() ?: mutableListOf(RuleTrigger())
    )}
    var showAppPicker by remember { mutableStateOf(false) }
    var sRate by remember { mutableFloatStateOf(existing?.speechRate ?: 1.0f) }
    var vol   by remember { mutableFloatStateOf(existing?.volume ?: 1.0f) }
    var pit   by remember { mutableFloatStateOf(existing?.pitch ?: 1.0f) }
    var ding  by remember { mutableStateOf(existing?.dingBeforeSpeak ?: false) }
    var custom by remember { mutableStateOf(existing?.useCustomTts ?: true) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {

            Text(if (existing == null) "เพิ่ม" else "แก้ไข",
                fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
            Text("กำหนดแอพและเงื่อนไขการพูด", fontSize = 13.sp, color = t.textSecondary)

            // App info
            Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ข้อมูลแอพ", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = t.accent, letterSpacing = 0.5.sp, modifier = Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(10.dp), color = t.accent.copy(.12f),
                            modifier = Modifier.clickable { showAppPicker = true }) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text("📱", fontSize = 13.sp)
                                Spacer(Modifier.width(4.dp))
                                Text("เลือกแอพ", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = t.accent)
                            }
                        }
                    }
                    NotifyTextField("Package Name", pkg, t) { pkg = it }
                    NotifyTextField("ชื่อแอพ (ใช้แสดงใน list)", name, t) { name = it }
                }
            }

            // Triggers
            Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("แจ้งเตือนแอพ", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = t.accent, letterSpacing = 0.5.sp, modifier = Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(8.dp), color = t.accent.copy(.12f),
                            modifier = Modifier.clickable {
                                triggers = (triggers + RuleTrigger()).toMutableList()
                            }) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Icon(Icons.Rounded.Add, null, tint = t.accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("เพิ่ม", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = t.accent)
                            }
                        }
                    }

                    triggers.forEachIndexed { i, trig ->
                        Surface(shape = RoundedCornerShape(12.dp), color = t.bgSurface.copy(.6f),
                            modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(t.accent.copy(.15f)),
                                        contentAlignment = Alignment.Center) {
                                        Text("${i + 1}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = t.accent)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (triggers.size > 1) {
                                        IconButton(onClick = {
                                            triggers = triggers.toMutableList().also { it.removeAt(i) }
                                        }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.Close, null, tint = t.textSecondary.copy(.6f),
                                                modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                NotifyTextField("Keyword ที่ดัก", trig.keyword, t) { kw ->
                                    triggers = triggers.toMutableList().also { it[i] = it[i].copy(keyword = kw) }
                                }
                                NotifyTextField("ข้อความที่พูด", trig.template, t, singleLine = false) { tpl ->
                                    triggers = triggers.toMutableList().also { it[i] = it[i].copy(template = tpl) }
                                }
                                // repeat picker
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("พูดซ้ำ", fontSize = 12.sp, color = t.textSecondary)
                                    listOf(1, 2, 3).forEach { n ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (trig.repeatCount == n) t.accent else t.bgSurfaceAlt,
                                            modifier = Modifier.clickable {
                                                triggers = triggers.toMutableList().also { it[i] = it[i].copy(repeatCount = n) }
                                            }
                                        ) {
                                            Text("${n}x", fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (trig.repeatCount == n) Color.White else t.textSecondary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Hint
            Surface(shape = RoundedCornerShape(12.dp), color = t.accentContainer.copy(.3f),
                modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Placeholders", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = t.accent)
                    Spacer(Modifier.height(6.dp))
                    Text("{ข้อความ}  body\n{หัวข้อ}     title\n{ยอด}       ตัวเลข\n{แต้ม}      จำนวนเต็ม\n{ชื่อ}       ชื่อผู้โอน",
                        fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = t.accent, lineHeight = 18.sp)
                }
            }

            // ── เสียงพูดของแอพนี้ ──
            Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🎵 เสียงพูดของแอพนี้", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = t.accent, letterSpacing = 0.5.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ใช้เสียงเฉพาะแอพ", fontSize = 12.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                        Switch(checked = custom, onCheckedChange = { custom = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
                    }
                    if (custom) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("เร็ว", fontSize = 12.sp, color = t.textSecondary, modifier = Modifier.width(44.dp))
                            Slider(value = sRate, onValueChange = { sRate = it }, valueRange = 0.5f..2f, steps = 14,
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent.copy(.5f)))
                            Text("%.1fx".format(sRate), fontSize = 11.sp, color = t.textSecondary, modifier = Modifier.width(36.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ดัง", fontSize = 12.sp, color = t.textSecondary, modifier = Modifier.width(44.dp))
                            Slider(value = vol, onValueChange = { vol = it }, valueRange = 0f..1f, steps = 10,
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent.copy(.5f)))
                            Text("%.0f%%".format(vol * 100), fontSize = 11.sp, color = t.textSecondary, modifier = Modifier.width(36.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("สูง/ต่ำ", fontSize = 12.sp, color = t.textSecondary, modifier = Modifier.width(44.dp))
                            Slider(value = pit, onValueChange = { pit = it }, valueRange = 0.5f..2f, steps = 14,
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent.copy(.5f)))
                            Text("%.1f".format(pit), fontSize = 11.sp, color = t.textSecondary, modifier = Modifier.width(36.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🔔 Ding ก่อนพูด", fontSize = 12.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                        Switch(checked = ding, onCheckedChange = { ding = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
                    }
                }
            }

            Button(onClick = {
                val valid = triggers.filter { it.keyword.isNotBlank() && it.template.isNotBlank() }
                if (pkg.isBlank() || valid.isEmpty()) return@Button
                onSave(UserRule(
                    id         = existing?.id ?: java.util.UUID.randomUUID().toString(),
                    appPackage = pkg.trim(),
                    appName    = name.trim().ifEmpty { pkg.trim() },
                    triggers   = valid,
                    enabled    = existing?.enabled ?: true,
                    speechRate = sRate,
                    volume     = vol,
                    pitch      = pit,
                    dingBeforeSpeak = ding,
                    useCustomTts    = custom
                ))
            }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = t.accent)) {
                Text("บันทึก", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showAppPicker) {
        AppPickerSheet(theme = t,
            onSelect  = { selPkg, selName -> pkg = selPkg; name = selName; showAppPicker = false },
            onDismiss = { showAppPicker = false })
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// APP PICKER
// ─────────────────────────────────────────────────────────────────────────────
data class InstalledApp(val label: String, val packageName: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPickerSheet(
    theme: AppThemeColors, onSelect: (String, String) -> Unit, onDismiss: () -> Unit
) {
    val t       = theme
    val context = LocalContext.current
    var query   by remember { mutableStateOf("") }

    @SuppressLint("NewApi")
    val apps = remember {
        val pm    = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            android.content.pm.PackageManager.PackageInfoFlags.of(
                android.content.pm.PackageManager.GET_ACTIVITIES.toLong())
        else null
        val pkgs  = if (flags != null) pm.getInstalledPackages(flags)
            else @Suppress("DEPRECATION") pm.getInstalledPackages(android.content.pm.PackageManager.GET_ACTIVITIES)
        pkgs.filter { it.activities != null && it.activities!!.isNotEmpty() }
            .mapNotNull { p -> p.applicationInfo?.let { ai -> InstalledApp(pm.getApplicationLabel(ai).toString(), p.packageName) } }
            .sortedBy { it.label.lowercase() }
    }

    val filtered = remember(query) {
        if (query.isBlank()) apps
        else apps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Text("เลือกแอพ", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                color = t.textPrimary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            OutlinedTextField(value = query, onValueChange = { query = it },
                placeholder = { Text("ค้นหาแอพ...", fontSize = 13.sp) },
                singleLine = true, shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = t.accent, unfocusedBorderColor = t.borderVariant, cursorColor = t.accent),
                modifier  = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                textStyle = TextStyle(fontSize = 13.sp, color = t.textPrimary))
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(filtered) { app ->
                    val (ic1, ic2) = packageToGradient(app.packageName)
                    val icon = rememberAppIconBitmap(app.packageName)
                    Row(modifier = Modifier.fillMaxWidth()
                        .clickable { onSelect(app.packageName, app.label) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (icon != null) {
                            Image(bitmap = icon, contentDescription = null,
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)))
                        } else {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                .background(Brush.linearGradient(listOf(ic1, ic2))),
                                contentAlignment = Alignment.Center) {
                                Text(app.label.firstOrNull()?.uppercase() ?: "?", fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold, color = Color.White)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, fontSize = 10.sp, color = t.textSecondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(color = t.borderVariant.copy(.4f), thickness = 0.5.dp)
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// HELPERS
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun NotifyTextField(
    label: String, value: String, t: AppThemeColors,
    singleLine: Boolean = true, onValue: (String) -> Unit
) {
    OutlinedTextField(value = value, onValueChange = onValue, label = { Text(label, fontSize = 12.sp) },
        singleLine = singleLine, minLines = if (!singleLine) 2 else 1,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor   = t.accent, unfocusedBorderColor = t.borderVariant,
            focusedLabelColor    = t.accent, unfocusedLabelColor  = t.textSecondary, cursorColor = t.accent),
        modifier  = Modifier.fillMaxWidth(),
        textStyle = TextStyle(fontSize = 13.sp, color = t.textPrimary))
}

private fun isNLSEnabled(ctx: Context): Boolean {
    val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
    return flat.split(":").any { ComponentName.unflattenFromString(it)?.packageName == ctx.packageName }
}

@Composable
private fun rememberAppIconBitmap(pkg: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(pkg) {
        try {
            context.packageManager.getApplicationIcon(pkg).toBitmap().asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }
}

private fun Modifier.scaleModifier(scale: Float) = this.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout((placeable.width * scale).toInt(), (placeable.height * scale).toInt()) {
        placeable.placeRelative(
            (-(placeable.width  * (1 - scale)) / 2).toInt(),
            (-(placeable.height * (1 - scale)) / 2).toInt()
        )
    }
}

