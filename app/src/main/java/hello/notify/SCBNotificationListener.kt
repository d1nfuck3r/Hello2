package hello.notify

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class SCBNotificationListener : NotificationListenerService() {

    companion object {
        private const val LINEMAN_PKG   = "com.linecorp.lineman.driver"
        private const val LINEMAN_TITLE = "กำลังรับงาน"
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        val ctx = applicationContext

        if (pkg == LINEMAN_PKG || pkg.contains("lineman") || pkg.contains("linecorp")) {
            val title = sbn.notification?.extras?.getString("android.title") ?: ""
            val text  = sbn.notification?.extras?.getCharSequence("android.text")?.toString() ?: ""
            android.util.Log.d("NLS_DEBUG", "LINEMAN pkg=$pkg title=$title text=$text")
            LogBus.log("lineman", "title=$title")
        }

        if (pkg == LINEMAN_PKG) {
            val title = sbn.notification?.extras?.getString("android.title") ?: ""
            if (title.contains(LINEMAN_TITLE)) {
                GeofenceService.setLinemanActive(ctx, true)
            }
        }

        // ── Rule matching ──────────────────────────────────────────────────
        val rules = RuleStore.load(ctx).filter { it.enabled && it.appPackage == pkg }
        if (rules.isEmpty()) return

        val extras = sbn.notification?.extras ?: return
        val title  = extras.getString("android.title") ?: ""
        val body   = extras.getCharSequence("android.text")?.toString() ?: ""
        val full   = "$title $body"

        LogBus.log(pkg, full)

        outer@ for (rule in rules) {
            for (trigger in rule.triggers) {
                if (full.contains(trigger.keyword, ignoreCase = true)) {
                    val vars = VarExtractor.extract(full)
                    val text = VarExtractor.format(trigger.template, vars)
                    if (BlacklistStore.isBlocked(ctx, text)) {
                        LogBus.log(pkg, "BLOCKED: $text"); break@outer
                    }
                    LogBus.logSpeak(pkg, "SPEAK x${trigger.repeatCount}: $text", text)
                    // ถ้าปิด enableCustomTts → ใช้ค่า master แทนค่าของ rule แต่ละแอป
                    val effectiveRule = resolveRuleWithMaster(ctx, rule)
                    repeat(trigger.repeatCount.coerceIn(1, 3)) { TTSBus.speak(text, effectiveRule) }
                    break@outer
                }
            }
        }
    }

    /** ถ้า master เปิดใช้ custom → คืน rule เดิม; ถ้าปิด → ทับด้วยค่า master */
    private fun resolveRuleWithMaster(ctx: android.content.Context, rule: UserRule): UserRule {
        val master = MasterTtsStore.load(ctx)
        return if (master.enableCustomTts) {
            rule
        } else {
            rule.copy(
                speechRate = master.speechRate,
                volume = master.volume,
                pitch = master.pitch,
                dingBeforeSpeak = master.dingBeforeSpeak
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName != LINEMAN_PKG) return
        val ctx = applicationContext

        // เช็คว่ายังมี "กำลังรับงาน" notification อยู่มั้ย
        val stillActive = try {
            activeNotifications?.any { n ->
                n.packageName == LINEMAN_PKG &&
                (n.notification?.extras?.getString("android.title") ?: "").contains(LINEMAN_TITLE)
            } ?: false
        } catch (_: Exception) { false }

        if (!stillActive && GeofenceService.linemanActive) {
            // ไม่มีแล้ว → pause (ไม่ stop)
            GeofenceService.setLinemanActive(ctx, false)
        }
    }
}
