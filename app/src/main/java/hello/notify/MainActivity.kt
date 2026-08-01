package hello.notify

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        val prefs    = newBase.getSharedPreferences("hello_prefs", Context.MODE_PRIVATE)
        val langCode = prefs.getString("user_language_code", "th") ?: "th"
        val locale   = Locale.forLanguageTag(langCode)
        Locale.setDefault(locale)
        val config   = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    private fun checkOnboarding(context: Context, onDone: () -> Unit) {
        val prefs = context.getSharedPreferences("hello_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("onboarding_done", false)) {
            onDone()
            return
        }
        setContent {
            val isDark  = isSystemInDarkTheme()
            val theme: AppThemeColors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val scheme = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                val base   = if (isDark) DarkTheme else LightTheme
                base.copy(accent = scheme.primary, accentAlt = scheme.secondary, accentContainer = scheme.primaryContainer,
                    onAccentContainer = scheme.onPrimaryContainer, accentTertiary = scheme.tertiary,
                    accentTertiaryContainer = scheme.tertiaryContainer, bgPrimary = scheme.background,
                    bgSurface = scheme.surface, bgSurfaceAlt = scheme.surfaceVariant, textPrimary = scheme.onSurface,
                    textSecondary = scheme.onSurfaceVariant, border = scheme.outline, borderVariant = scheme.outlineVariant,
                    dockBg = scheme.surfaceContainer, dockForeground = scheme.primary)
            } else { if (isDark) DarkTheme else LightTheme }
            CompositionLocalProvider(LocalTheme provides theme) {
                Surface(color = theme.bgPrimary) {
                    OnboardingScreen(theme = theme, onComplete = {
                        prefs.edit().putBoolean("onboarding_done", true).apply()
                        onDone()
                    })
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        checkOnboarding(this) {
            setContent {
                val isDark   = isSystemInDarkTheme()
                val context  = this@MainActivity

                // Monet Dynamic Color — Android 12+ only
                val theme: AppThemeColors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val scheme = if (isDark) dynamicDarkColorScheme(context)
                                 else dynamicLightColorScheme(context)
                    val base   = if (isDark) DarkTheme else LightTheme
                    base.copy(
                        accent                  = scheme.primary,
                        accentAlt               = scheme.secondary,
                        accentContainer         = scheme.primaryContainer,
                        onAccentContainer       = scheme.onPrimaryContainer,
                        accentTertiary          = scheme.tertiary,
                        accentTertiaryContainer = scheme.tertiaryContainer,
                        bgPrimary               = scheme.background,
                        bgSurface               = scheme.surface,
                        bgSurfaceAlt            = scheme.surfaceVariant,
                        textPrimary             = scheme.onSurface,
                        textSecondary           = scheme.onSurfaceVariant,
                        border                  = scheme.outline,
                        borderVariant           = scheme.outlineVariant,
                        dockBg                  = scheme.surfaceContainer,
                        dockForeground          = scheme.primary
                    )
                } else {
                    if (isDark) DarkTheme else LightTheme
                }

                CompositionLocalProvider(LocalTheme provides theme) {
                    Surface(color = theme.bgPrimary) {
                        NotifyScreen()
                    }
                }
            }
        }
    }
}
// ─────────────────────────────────────────────────────────────────────────────
// ONBOARDING SCREEN — ครั้งแรกที่เปิดแอพ
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun OnboardingScreen(theme: AppThemeColors, onComplete: () -> Unit) {
    val t = theme
    var page by remember { mutableIntStateOf(0) }
    val pages = listOf(
        Triple("👋 ยินดีต้อนรับ!", "แอพ Hello Notify จะคอยอ่านการแจ้งเตือนจากแอพต่างๆ ให้คุณฟัง\n" +
                "และจับเวลาทำงานแบบอัตโนมัติ", "📱"),
        Triple("🔔 ขั้นตอนที่ 1: เปิดสิทธิ์", "ไปที่ Settings > Notification Access\n" +
                "เปิด \"Hello Notify\" เพื่อให้แอพสามารถอ่านการแจ้งเตือนจากแอพอื่นได้",
            "🔔"),
        Triple("📋 ขั้นตอนที่ 2: ตั้งค่า Rules", "เพิ่มแอพที่คุณต้องการให้อ่าน\n" +
                "เช่น LINE, TrueMoney, KBank, SCB\n" +
                "ตั้งคำค้นหา (keyword) และข้อความที่จะพูด",
            "📋"),
        Triple("📍 ขั้นตอนที่ 3: กำหนด Zone", "ไปที่ Map นับเวลามังกร\n" +
                "นำเข้าไฟล์ KML หรือวาดโซนด้วยตัวเอง\n" +
                "ระบบจะจับเวลาอัตโนมัติเมื่อคุณอยู่ในโซน",
            "📍"),
        Triple("🎯 เป้าหมายรายวัน", "ตลอดวัน: เป้าหมาย 10 ชั่วโมง\n" +
                "ชั่วโมงอิน: เป้าหมาย 8 ชั่วโมง\n" +
                "ระบบจะพูดแจ้งเตือนตลอดทั้งวัน",
            "🎯"),
        Triple("⚙️ พร้อมแล้ว!", "คุณสามารถ:\n" +
                "• Export/Import ข้อมูลแบ็คอัพ\n" +
                "• ดูประวัติ Log ย้อนหลัง\n" +
                "• ตั้ง Blacklist คำที่ไม่ต้องการให้พูด\n" +
                "• ปรับแต่งธีมสีสัน",
            "🚀")
    )

    Surface(color = t.bgPrimary, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
            verticalArrangement = Arrangement.SpaceBetween) {

            // Progress dots
            Row(horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                pages.indices.forEach { i ->
                    Box(Modifier.size(if (i == page) 24.dp else 8.dp).height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (i <= page) t.accent else t.border))
                    if (i < pages.lastIndex) Spacer(Modifier.width(4.dp))
                }
            }

            Spacer(Modifier.height(32.dp))

            // Content
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(pages[page].third, fontSize = 64.sp)
                Spacer(Modifier.height(24.dp))
                Text(pages[page].first, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                    color = t.textPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(pages[page].second, fontSize = 15.sp, color = t.textSecondary,
                    textAlign = TextAlign.Center, lineHeight = 24.sp)
            }

            Spacer(Modifier.height(24.dp))

            // Buttons
            Row(modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page > 0) {
                    OutlinedButton(onClick = { page-- },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = t.textSecondary)) {
                        Text("กลับ", fontSize = 15.sp)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                Button(onClick = {
                    if (page < pages.lastIndex) page++ else onComplete()
                }, modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accent)) {
                    Text(if (page < pages.lastIndex) "ต่อไป" else "เริ่มใช้เลย!",
                        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
