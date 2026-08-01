package hello.notify

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZoneMapScreen(theme: AppThemeColors, onBack: () -> Unit) {
    val t       = theme
    val context = LocalContext.current
    var zones         by remember { mutableStateOf(ZoneStore.load(context)) }
    var intervalMin   by remember { mutableStateOf(ZoneStore.getIntervalMinutes(context)) }
    // sync จาก service จริง ไม่ใช่ local state
    var isRunning     by remember { mutableStateOf(GeofenceService.isRunning) }
    var isPaused      by remember { mutableStateOf(GeofenceService.isPaused) }
    var showResults       by remember { mutableStateOf(false) }
    var showFab           by remember { mutableStateOf(false) }
    var showZoneList      by remember { mutableStateOf(false) }
    var showIntervalSheet by remember { mutableStateOf(false) }
    var showZoneSheet     by remember { mutableStateOf<SavedZone?>(null) }
    var showScheduleSheet by remember { mutableStateOf(false) }
    var myLocOverlay: MyLocationNewOverlay? by remember { mutableStateOf(null) }
    val gson = remember { Gson() }

    // timer state
    var timer1Ms  by remember { mutableStateOf(0L) }
    var timer2Ms  by remember { mutableStateOf(0L) }
    var outZoneMs by remember { mutableStateOf(0L) }
    var inZone    by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        GeofenceService.TimerBus.onUpdate = { t1, t2, out, iz ->
            timer1Ms = t1; timer2Ms = t2; outZoneMs = out; inZone = iz
        }
        isRunning = GeofenceService.isRunning
        isPaused  = GeofenceService.isPaused
        onDispose { GeofenceService.TimerBus.onUpdate = null }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms[Manifest.permission.ACCESS_FINE_LOCATION] == true)
            Toast.makeText(context, "ได้รับสิทธิ์ Location แล้ว", Toast.LENGTH_SHORT).show()
    }

    val kmlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                val stream = context.contentResolver.openInputStream(it) ?: return@let
                val parsed = KmlParser.parse(stream)
                if (parsed.isEmpty()) {
                    Toast.makeText(context, "ไม่มี Zone", Toast.LENGTH_SHORT).show()
                    return@let
                }
                for (kz in parsed) {
                    val pointsJson = gson.toJson(kz.points.map { p -> listOf(p.latitude, p.longitude) })
                    ZoneStore.upsert(context, SavedZone(name = kz.name, pointsJson = pointsJson))
                }
                zones = ZoneStore.load(context)
                Toast.makeText(context, "Import สำเร็จ ${parsed.size} zone", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Import ล้มเหลว: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {

        // ── Fullscreen OSM Map ─────────────────────────────────────────────
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                Configuration.getInstance().userAgentValue = ctx.packageName
                val map = MapView(ctx)
                map.setTileSource(TileSourceFactory.MAPNIK)
                map.setMultiTouchControls(true)
                map.controller.setZoom(13.0)
                map.controller.setCenter(GeoPoint(13.7563, 100.5018))
                val overlay = MyLocationNewOverlay(GpsMyLocationProvider(ctx), map)
                overlay.enableMyLocation()
                overlay.enableFollowLocation()
                map.overlays.add(overlay)
                myLocOverlay = overlay
                map
            },
            update = { map ->
                map.overlays.removeAll { it is Polygon }
                for (zone in zones) {
                    val pts = try {
                        val arr: List<List<Double>> = gson.fromJson(zone.pointsJson,
                            object : com.google.gson.reflect.TypeToken<List<List<Double>>>() {}.type)
                        arr.map { GeoPoint(it[0], it[1]) }
                    } catch (_: Exception) { emptyList() }
                    if (pts.size < 3) continue
                    val poly = Polygon(map)
                    poly.points = pts; poly.title = zone.name
                    poly.fillPaint.color    = android.graphics.Color.argb(60, 33, 150, 243)
                    poly.outlinePaint.color = android.graphics.Color.argb(200, 33, 150, 243)
                    poly.outlinePaint.strokeWidth = 3f
                    map.overlays.add(poly)
                }
                map.invalidate()
            }
        )

        // ── Top bar ────────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(shape = CircleShape, color = t.bgSurface.copy(.92f), shadowElevation = 4.dp) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.ArrowBack, null, tint = t.textPrimary)
                }
            }
            Surface(shape = RoundedCornerShape(20.dp), color = t.bgSurface.copy(.92f), shadowElevation = 4.dp) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Text("Dragon Area", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                    Text("${zones.size} Zone", fontSize = 11.sp, color = t.textSecondary)
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(20.dp), color = t.bgSurface.copy(.92f), shadowElevation = 4.dp,
                modifier = Modifier.clickable { showIntervalSheet = true }) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, null, tint = t.accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (intervalMin == 0) "Realtime" else "${intervalMin}m",
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = t.accent)
                }
            }
            // results
            Surface(shape = CircleShape, color = t.bgSurface.copy(.92f), shadowElevation = 4.dp,
                modifier = Modifier.clickable { showResults = true }) {
                IconButton(modifier = Modifier.size(40.dp), onClick = { showResults = true }) {
                    Icon(Icons.Rounded.BarChart, null, tint = t.textPrimary)
                }
            }
            // pause (แสดงเฉพาะตอน running)
            if (isRunning) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFFF59E0B).copy(.9f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.clickable {
                        if (isPaused) { GeofenceService.resume(context); isPaused = false }
                        else          { GeofenceService.pause(context);  isPaused = true  }
                    }
                ) {
                    Text(if (isPaused) "▶" else "⏸️",
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
            // start/stop
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isRunning) Color(0xFFEF4444) else t.accent,
                shadowElevation = 4.dp,
                modifier = Modifier.clickable {
                    val hasLoc = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (!hasLoc) {
                        permLauncher.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION))
                        return@clickable
                    }
                    if (isRunning) {
                        GeofenceService.stop(context); isRunning = false; isPaused = false
                    } else {
                        if (zones.isEmpty()) { Toast.makeText(context, "ยังไม่มี Zone", Toast.LENGTH_SHORT).show(); return@clickable }
                        GeofenceService.start(context, intervalMin); isRunning = true; isPaused = false
                    }
                }
            ) {
                Text(if (isRunning) "⏹" else "▶",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }

        // ── Timer panel (ซ้ายล่าง) ────────────────────────────────────────
        if (isRunning || !isRunning) { // แสดงเสมอถ้ามี :eckpoint
            val cp = remember { TimerCheckpointStore.load(context) }
            val today = remember { TimerCheckpointStore.today(context) }
            val hasCheckpoint = cp != null && cp.date == today && !isRunning

            if (isRunning || hasCheckpoint) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = t.bgSurface.copy(.92f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(start = 12.dp, bottom = 16.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isRunning) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(16.dp).clip(CircleShape)
                                    .background(if (isPaused) Color(0xFFF59E0B)
                                                else if (inZone) Color(0xFF22C55E)
                                                else Color(0xFFEF4444)))
                                Spacer(Modifier.width(10.dp))
                                Text(if (isPaused) "หยุดชั่วคราว"
                                     else if (inZone) "ใน Zone" else "นอก Zone",
                                    fontSize = 11.sp, color = t.textSecondary)
                            }
                            Text("💴 ตลอดวัน: ${formatMs(timer1Ms)}",
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                            Text("💶 ชั่วโมงอิน ${formatMs(timer2Ms)}",
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = t.accent)
                        } else if (hasCheckpoint) {
                            Text("📌 checkpoint", fontSize = 10.sp, color = t.textSecondary)
                            Text("⏱ ${formatMs(cp!!.timer1Ms)}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                            Text("⚡ ${formatMs(cp.timer2Ms)}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = t.accent)
                            // ปุ่ม Force Continue ซ่อนอยู่
                            Spacer(Modifier.height(4.dp))
                            Surface(shape = RoundedCornerShape(8.dp), color = t.accent.copy(.15f),
                                modifier = Modifier.clickable {
                                    GeofenceService.setLinemanActive(context, true)
                                }) {
                                Text("▶ Force Continue", fontSize = 10.sp,
                                    color = t.accent, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
            }
        }

        // ── Right side buttons ─────────────────────────────────────────────
        Column(
            modifier = Modifier.align(Alignment.CenterEnd).statusBarsPadding()
                .padding(end = 12.dp, top = 80.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(shape = CircleShape, color = t.bgSurface.copy(.92f), shadowElevation = 4.dp) {
                IconButton(onClick = {
                    val hasLoc = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (!hasLoc) { permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)); return@IconButton }
                    myLocOverlay?.enableFollowLocation()
                    Toast.makeText(context, "กำลังหาตำแหน่ง...", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.MyLocation, null, tint = t.accent)
                }
            }
            Surface(shape = CircleShape, color = t.bgSurface.copy(.92f), shadowElevation = 4.dp) {
                IconButton(onClick = { showZoneList = true }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.Layers, null, tint = t.textPrimary)
                }
            }
        }

        // ── FAB ────────────────────────────────────────────────────────────
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.End
        ) {
            if (showFab) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = RoundedCornerShape(8.dp), color = t.bgSurface.copy(.95f)) {
                        Text("ตั้งเวลา", fontSize = 12.sp, color = t.textPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                    Surface(shape = CircleShape, color = t.bgSurface, shadowElevation = 4.dp) {
                        IconButton(onClick = { showFab = false; showScheduleSheet = true },
                            modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Rounded.Schedule, null, tint = t.accent)
                        }
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = t.bgSurface.copy(.95f)) {
                        Text("Import Zone", fontSize = 12.sp, color = t.textPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                    Surface(shape = CircleShape, color = t.bgSurface, shadowElevation = 4.dp) {
                        IconButton(onClick = {
                            showFab = false
                            kmlLauncher.launch(arrayOf(
                                "application/vnd.google-earth.kml+xml", "text/xml", "*/*"))
                        }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Rounded.FileUpload, null, tint = t.accent)
                        }
                    }
                }
            }
            FloatingActionButton(onClick = { showFab = !showFab },
                containerColor = t.accent, contentColor = Color.White, shape = CircleShape) {
                Icon(if (showFab) Icons.Rounded.Close else Icons.Rounded.Add, null)
            }
        }

    }

    // ── Schedule sheet ─────────────────────────────────────────────────────
    if (showScheduleSheet) {
        ScheduleSheet(theme = t, onDismiss = { showScheduleSheet = false })
    }

    // ── Results sheet ──────────────────────────────────────────────────────
    if (showResults) {
        ResultsSheet(theme = t, context = context, onDismiss = { showResults = false })
    }

    // ── Zone list sheet ────────────────────────────────────────────────────
    if (showZoneList) {
        ModalBottomSheet(onDismissRequest = { showZoneList = false },
            containerColor = t.bgSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Zone ทั้งหมด", fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                if (zones.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                        Text("ยังไม่มี Zone", fontSize = 13.sp, color = t.textSecondary)
                    }
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 480.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(zones) { _, zone ->
                            ZoneRow(zone = zone, theme = t,
                                onToggle = { ZoneStore.upsert(context, zone.copy(enabled = !zone.enabled)); zones = ZoneStore.load(context) },
                                onEdit   = { showZoneSheet = zone; showZoneList = false },
                                onDelete = { ZoneStore.delete(context, zone.id); zones = ZoneStore.load(context) }
                            )
                        }
                    }
                }
            }
        }
    }

    // ── Interval sheet ─────────────────────────────────────────────────────
    if (showIntervalSheet) {
        ModalBottomSheet(onDismissRequest = { showIntervalSheet = false },
            containerColor = t.bgSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ความถี่การตรวจ", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                Spacer(Modifier.height(4.dp))
                listOf(0 to "Realtime (~5 วิ)", 1 to "1 นาที", 5 to "5 นาที",
                    10 to "10 นาที", 30 to "30 นาที").forEach { (min, label) ->
                    Surface(shape = RoundedCornerShape(14.dp),
                        color = if (intervalMin == min) t.accent else t.bgSurfaceAlt,
                        modifier = Modifier.fillMaxWidth().clickable {
                            intervalMin = min; ZoneStore.setIntervalMinutes(context, min); showIntervalSheet = false
                        }) {
                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            color = if (intervalMin == min) Color.White else t.textPrimary,
                            modifier = Modifier.padding(16.dp))
                    }
                }
            }
        }
    }

    // ── Zone edit sheet ────────────────────────────────────────────────────
    showZoneSheet?.let { zone ->
        ZoneEditSheet(zone = zone, theme = t,
            onSave = { updated -> ZoneStore.upsert(context, updated); zones = ZoneStore.load(context); showZoneSheet = null },
            onDismiss = { showZoneSheet = null })
    }
}

@Composable
private fun ZoneRow(zone: SavedZone, theme: AppThemeColors,
    onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val t = theme
    Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(t.accent.copy(.15f)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Place, null, tint = t.accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(zone.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = t.textPrimary)
                Text(if (zone.enabled) "เปิดใช้งาน" else "ปิด", fontSize = 11.sp, color = t.textSecondary)
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Edit, null, tint = t.textSecondary, modifier = Modifier.size(16.dp)) }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Delete, null, tint = t.textSecondary, modifier = Modifier.size(16.dp)) }
            Switch(checked = zone.enabled, onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// RESULTS SHEET
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResultsSheet(theme: AppThemeColors, context: Context, onDismiss: () -> Unit) {
    val t = theme
    var sessions by remember { mutableStateOf(SessionStore.load(context)) }
    var editTarget by remember { mutableStateOf<SessionRecord?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("📊 ประวัติ Session", fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold, color = t.textPrimary)
                    Text("${sessions.size} session", fontSize = 12.sp, color = t.textSecondary)
                }
                TextButton(onClick = {
                    SessionStore.clear(context); sessions = emptyList()
                }) { Text("ล้าง", color = Color(0xFFEF4444)) }
            }

            if (sessions.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text("ยังไม่มีข้อมูล", fontSize = 13.sp, color = t.textSecondary)
                }
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(sessions) { _, s ->
                        Surface(shape = RoundedCornerShape(16.dp), color = t.bgSurfaceAlt,
                            modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(s.date, fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold, color = t.textPrimary)
                                    Spacer(Modifier.width(8.dp))
                                    Text("${s.startTime} – ${s.endTime}", fontSize = 12.sp, color = t.textSecondary)
                                    Spacer(Modifier.weight(1f))
                                    Surface(shape = RoundedCornerShape(8.dp), color = t.accent.copy(.12f),
                                        modifier = Modifier.clickable { editTarget = s }) {
                                        Text("✏️ แก้ไข", fontSize = 11.sp, color = t.accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                                HorizontalDivider(color = t.border.copy(.3f), thickness = 0.5.dp)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text("💴 ตลอดวัน", fontSize = 10.sp, color = t.textSecondary)
                                        Text(formatMs(s.timer1Ms), fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("💶 ชั่วโมงอิน", fontSize = 10.sp, color = t.textSecondary)
                                        Text(formatMs(s.timer2Ms), fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold, color = t.accent)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text("🟢 ในโซน", fontSize = 10.sp, color = t.textSecondary)
                                        Text(formatMs(s.inZoneMs), fontSize = 12.sp, color = t.textPrimary)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("🔴 นอกโซน", fontSize = 10.sp, color = t.textSecondary)
                                        Text(formatMs(s.outZoneMs), fontSize = 12.sp, color = t.textPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editTarget?.let { s ->
        EditSessionSheet(session = s, theme = t,
            onSave = { updated ->
                val list = SessionStore.load(context).toMutableList()
                val idx = list.indexOfFirst { it.id == updated.id }
                if (idx >= 0) list[idx] = updated
                context.getSharedPreferences("notify_sessions", android.content.Context.MODE_PRIVATE)
                    .edit().putString("sessions_json", com.google.gson.Gson().toJson(list)).apply()
                // อัพเดท checkpoint ถ้าเป็นวันนี้
                if (updated.date == TimerCheckpointStore.today(context)) {
                    TimerCheckpointStore.save(context, TimerCheckpoint(
                        date = updated.date, timer1Ms = updated.timer1Ms, timer2Ms = updated.timer2Ms,
                        savedAt = System.currentTimeMillis()))
                    if (GeofenceService.isRunning) {
                        GeofenceService.TimerBus.lastTimer1 = updated.timer1Ms
                        GeofenceService.TimerBus.lastTimer2 = updated.timer2Ms
                    }
                }
                sessions = SessionStore.load(context)
                editTarget = null
            },
            onDismiss = { editTarget = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSessionSheet(
    session: SessionRecord, theme: AppThemeColors,
    onSave: (SessionRecord) -> Unit, onDismiss: () -> Unit
) {
    val t = theme

    fun Long.toH() = (this / 3_600_000).toInt()
    fun Long.toM() = ((this % 3_600_000) / 60_000).toInt()
    fun hm(h: Int, m: Int) = h * 3_600_000L + m * 60_000L

    var t1h by remember { mutableStateOf(session.timer1Ms.toH()) }
    var t1m by remember { mutableStateOf(session.timer1Ms.toM()) }
    var t2h by remember { mutableStateOf(session.timer2Ms.toH()) }
    var t2m by remember { mutableStateOf(session.timer2Ms.toM()) }

    fun addMinutes(h: Int, m: Int, delta: Int): Pair<Int, Int> {
        val total = (h * 60 + m + delta).coerceIn(0, 23 * 60 + 59)
        return total / 60 to total % 60
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {

            Text("📝 แก้ไขเวลา ${session.date}", fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold, color = t.textPrimary)

            @Composable
            fun TimerEditor(label: String, h: Int, m: Int, color: androidx.compose.ui.graphics.Color,
                            onAdd: (Int) -> Unit) {
                Surface(shape = RoundedCornerShape(14.dp), color = t.bgSurfaceAlt,
                    modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
                            Spacer(Modifier.weight(1f))
                            Text("%02d:%02d".format(h, m), fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold, color = color)
                            Spacer(Modifier.width(6.dp))
                            Text("(${formatMs(h * 3_600_000L + m * 60_000L)})",
                                fontSize = 11.sp, color = t.textSecondary)
                        }
                        // ปุ่มบวก
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(+1, +5, +10, +30, +60).forEach { delta ->
                                Surface(shape = RoundedCornerShape(8.dp), color = color.copy(.15f),
                                    modifier = Modifier.weight(1f).clickable { onAdd(delta) }) {
                                    Text("+${if (delta >= 60) "${delta/60}ชม" else "${delta}น"}",
                                        fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color,
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                        // ปุ่มลบ
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(-1, -5, -10, -30, -60).forEach { delta ->
                                Surface(shape = RoundedCornerShape(8.dp),
                                    color = t.textSecondary.copy(.10f),
                                    modifier = Modifier.weight(1f).clickable { onAdd(delta) }) {
                                    Text("${if (delta <= -60) "${delta/60}ชม" else "${delta}น"}",
                                        fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                        color = t.textSecondary,
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }

            TimerEditor("💴 ตลอดวัน", t1h, t1m, t.textPrimary) { delta ->
                val (h, m) = addMinutes(t1h, t1m, delta); t1h = h; t1m = m
            }
            TimerEditor("💶 ชั่วโมงอิน", t2h, t2m, t.accent) { delta ->
                val (h, m) = addMinutes(t2h, t2m, delta); t2h = h; t2m = m
            }

            Surface(shape = RoundedCornerShape(14.dp), color = t.accent,
                modifier = Modifier.fillMaxWidth().clickable {
                    val tid = session.id; val tdate = session.date
                    val tstart = session.startTime; val tend = session.endTime
                    val toutMs = session.outZoneMs
                    onSave(hello.notify.SessionRecord(
                        id = tid, date = tdate,
                        startTime = tstart, endTime = tend,
                        timer1Ms = hm(t1h, t1m), timer2Ms = hm(t2h, t2m),
                        inZoneMs = hm(t1h, t1m), outZoneMs = toutMs
                    ))
                }) {
                Text("บันทึก", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.padding(16.dp))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZoneEditSheet(
    zone: SavedZone,
    theme: AppThemeColors,
    onSave: (SavedZone) -> Unit,
    onDismiss: () -> Unit
) {
    val t = theme
    var name by remember { mutableStateOf(zone.name) }
    var enterMsg by remember { mutableStateOf(zone.enterMessage) }
    var exitMsg by remember { mutableStateOf(zone.exitMessage) }
    var dayMsg by remember { mutableStateOf(zone.daySummaryMessage) }
    var eveMsg by remember { mutableStateOf(zone.eveningSummaryMessage) }
    var notEnough by remember { mutableStateOf(zone.notEnoughTimeMessage) }
    var timeoutMsg by remember { mutableStateOf(zone.timeoutMessage) }
    var sRate by remember { mutableFloatStateOf(zone.speechRate) }
    var vol by remember { mutableFloatStateOf(zone.volume) }
    var pit by remember { mutableFloatStateOf(zone.pitch) }
    var ding by remember { mutableStateOf(zone.dingBeforeSpeak) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = t.bgSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.border) }) {
        Column(modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .verticalScroll(rememberScrollState())) {

            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("ชื่อโซน") },
                modifier = Modifier.fillMaxWidth(), colors = ztfColors(t))

            Text("✉️ ข้อความเข้า/ออก", fontSize = 14.sp, color = t.textPrimary, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = enterMsg, onValueChange = { enterMsg = it }, label = { Text("เข้าโซน") },
                modifier = Modifier.fillMaxWidth(), colors = ztfColors(t), minLines = 2)
            OutlinedTextField(value = exitMsg, onValueChange = { exitMsg = it }, label = { Text("ออกโซน") },
                modifier = Modifier.fillMaxWidth(), colors = ztfColors(t), minLines = 2)

            Divider(color = t.border.copy(.5f))
            Text("🗣️ ข้อความสรุปเวลา/เป้าหมาย (ปล่อยว่าง = ใช้ default ระบบ)", fontSize = 13.sp, color = t.textSecondary)
            OutlinedTextField(value = dayMsg, onValueChange = { dayMsg = it }, label = { Text("สรุปช่วงเช้า (เที่ยง)") },
                modifier = Modifier.fillMaxWidth(), colors = ztfColors(t), minLines = 2)
            OutlinedTextField(value = eveMsg, onValueChange = { eveMsg = it }, label = { Text("สรุปช่วงเย็น/ตลอดวัน") },
                modifier = Modifier.fillMaxWidth(), colors = ztfColors(t), minLines = 2)
            OutlinedTextField(value = notEnough, onValueChange = { notEnough = it }, label = { Text("เวลาไม่พอถึงเป้า") },
                modifier = Modifier.fillMaxWidth(), colors = ztfColors(t), minLines = 2)
            OutlinedTextField(value = timeoutMsg, onValueChange = { timeoutMsg = it }, label = { Text("เหลือเวลาน้อย แจ้งเตือน pré") },
                modifier = Modifier.fillMaxWidth(), colors = ztfColors(t), minLines = 2)

            Divider(color = t.border.copy(.5f))
            Text("🔊 เสียงโซนนี้", fontSize = 14.sp, color = t.textPrimary, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("เร็ว", fontSize = 12.sp, color = t.textSecondary, modifier = Modifier.width(48.dp))
                Slider(value = sRate, onValueChange = { sRate = it }, valueRange = 0.5f..2f, steps = 14,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent.copy(.5f)))
                Text("%.1fx".format(sRate), fontSize = 11.sp, color = t.textSecondary, modifier = Modifier.width(36.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ดัง", fontSize = 12.sp, color = t.textSecondary, modifier = Modifier.width(48.dp))
                Slider(value = vol, onValueChange = { vol = it }, valueRange = 0f..1f, steps = 10,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent.copy(.5f)))
                Text("%.0f%%".format(vol * 100), fontSize = 11.sp, color = t.textSecondary, modifier = Modifier.width(36.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("สูง/ต่ำ", fontSize = 12.sp, color = t.textSecondary, modifier = Modifier.width(48.dp))
                Slider(value = pit, onValueChange = { pit = it }, valueRange = 0.5f..2f, steps = 14,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent.copy(.5f)))
                Text("%.1f".format(pit), fontSize = 11.sp, color = t.textSecondary, modifier = Modifier.width(36.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("🔔 ding ก่อนพูด", fontSize = 14.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
                Switch(checked = ding,
                    onCheckedChange = { ding = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = t.accent, checkedTrackColor = t.accent.copy(.3f)))
            }

            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = t.accent,
                modifier = Modifier.fillMaxWidth().clickable {
                    onSave(zone.copy(
                        name = name.trim(),
                        enterMessage = enterMsg,
                        exitMessage = exitMsg,
                        daySummaryMessage = dayMsg,
                        eveningSummaryMessage = eveMsg,
                        notEnoughTimeMessage = notEnough,
                        timeoutMessage = timeoutMsg,
                        speechRate = sRate,
                        volume = vol,
                        pitch = pit,
                        dingBeforeSpeak = ding
                    ))
                }) {
                Text("บันทึก", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.padding(16.dp), textAlign = TextAlign.Center)
            }
        }
    }
}



@Composable
private fun ztfColors(t: AppThemeColors) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = t.accent, unfocusedBorderColor = t.border,
    focusedTextColor = t.textPrimary, unfocusedTextColor = t.textPrimary,
    cursorColor = t.accent, focusedLabelColor = t.accent, unfocusedLabelColor = t.textSecondary
)
