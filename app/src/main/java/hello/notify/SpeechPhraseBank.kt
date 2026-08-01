package hello.notify

import java.util.Calendar
import java.util.Random

object SpeechPhraseBank {
    private val rng = Random()

    fun formatMsSpeech(ms: Long): String {
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        return when {
            h > 0 && m > 0 -> "${h}ชั่วโมง ${m}นาที"
            h > 0 -> "${h}ชั่วโมง"
            else -> "${m}นาที"
        }
    }

    fun remainingMinutesToday(ctx: android.content.Context? = null): Int {
        // ใช้เวลาเลิกงานจริงจาก Schedule แทน 23:00 ถ้ามี ctx
        val endMin = if (ctx != null) {
            ScheduleStore.todaySchedule(ctx)?.second ?: (23 * 60)
        } else (23 * 60)
        val c = Calendar.getInstance()
        val nowMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        // ถ้าเลยเวลาเลิกงานแล้ว เวลาที่เหลือ = 0
        return (endMin - nowMin).coerceAtLeast(0)
    }

    fun hasEnoughTimeRemaining(needMs: Long, ctx: android.content.Context? = null): Boolean {
        val remainMs = remainingMinutesToday(ctx) * 60_000L
        return remainMs >= needMs
    }

    fun pickTimer1(ms: Long, ctx: android.content.Context? = null, overrideMsg: String? = null): String {
        overrideMsg?.let { if (it.isNotBlank()) return it }
        val have = formatMsSpeech(ms)
        val needMs = (10 * 3_600_000L - ms).coerceAtLeast(0)
        val need = formatMsSpeech(needMs)
        val done = ms >= 10 * 3_600_000L

        if (done) {
            val phrases = listOf(
                "แจ้งเตือน ตลอดวัน ครบ 10 ชั่วโมงแล้ว เก่งมากเลยวันนี้",
                "แจ้งเตือน ทำได้ครบ 10 ชั่วโมงแล้ว ยอดเยี่ยมเลย"
            )
            return phrases[rng.nextInt(phrases.size)]
        }

        if (!hasEnoughTimeRemaining(needMs, ctx)) {
            val remain = formatMsSpeech(remainingMinutesToday(ctx) * 60_000L)
            val phrases = listOf(
                "แจ้งเตือน ตลอดวัน สะสมได้ $have แล้ว แต่เวลาที่เหลืออีก $remain ไม่พอที่จะเก็บอีก $need วิ่งต่อหรือกลับบ้านเลือกเอาเอง",
                "แจ้งเตือน เวลาเหลือแค่ $remain เอง ยังขาดอีก $need ยังไงก็ไม่ทันอยู่แล้ววันนี้วิ่งต่อหรือกลับบ้านเลือกเอาเอง",
                "แจ้งเตือน ทำได้ $have แต่เหลือเวลาแค่ $remain ต้องเก็บอีก $need คงไม่พอนะ วิ่งต่อหรือกลับบ้านเลือกเอาเอง",
                "แจ้งเตือน วันนี้มีเวลาเหลือ $remain ขาดอีก $need อาจไม่ถึงเป้าหมายนะ วิ่งต่อหรือกลับบ้านเลือกเอาเอง"
            )
            return phrases[rng.nextInt(phrases.size)]
        }

        val phrases = listOf(
            "แจ้งเตือน ตลอดวัน สะสมเวลาได้ $have แล้ว ยังขาดอีก $need ถึงจะครบ 10 ชั่วโมง",
            "แจ้งเตือน ตอนนี้มี $have ยังเหลืออีก $need ถึงจะครบ 10 ชั่วโมง",
            "แจ้งเตือน วันนี้สะสมได้ $have อีก $need ก็ครบ 10 ชั่วโมง",
            "แจ้งเตือน เวลา $have แล้ว สู้ต่ออีกนิด เหลือ $need ถึงจะครบ 10 ชั่วโมง"
        )
        return phrases[rng.nextInt(phrases.size)]
    }

    fun pickTimer2(ms: Long, ctx: android.content.Context? = null, overrideMsg: String? = null): String {
        overrideMsg?.let { if (it.isNotBlank()) return it }
        val have = formatMsSpeech(ms)
        val needMs = (8 * 3_600_000L - ms).coerceAtLeast(0)
        val need = formatMsSpeech(needMs)
        val done = ms >= 8 * 3_600_000L

        if (done) {
            val phrases = listOf(
                "แจ้งเตือน ชั่วโมงอิน ครบ 8 ชั่วโมงแล้ว เสร็จแล้ววันนี้",
                "แจ้งเตือน ครบ 8 ชั่วโมงอินแล้ว เก็บได้ครบเลย"
            )
            return phrases[rng.nextInt(phrases.size)]
        }

        if (!hasEnoughTimeRemaining(needMs, ctx)) {
            val remain = formatMsSpeech(remainingMinutesToday(ctx) * 60_000L)
            val phrases = listOf(
                "แจ้งเตือน ชั่วโมงอิน สะสมได้ $have แล้ว แต่เวลาเหลือแค่ $remain ไม่พอเก็บอีก $need หรอกนะ อยู่ต่อหรือกลับบ้านแล้วแต่มึงเลย",
                "แจ้งเตือน เวลาวันนี้เหลือ $remain ต้องเก็บอีก $need แต่ไม่ทันแล้ว อยู่ต่อหรือกลับบ้านแล้วแต่มึงเลย",
                "แจ้งเตือน ได้ $have แล้ว แต่เหลืออีก $need ซึ่งเกินเวลาที่มีอยู่แค่ $remain ไม่พอนะ อยู่ต่อหรือกลับบ้านแล้วแต่มึงเลย",
                "แจ้งเตือน เสียใจด้วย เหลือเวลา $remain แต่วันนี้ขาดอีก $need เก็บไม่ทัน อยู่ต่อหรือกลับบ้านแล้วแต่มึงเลย"
            )
            return phrases[rng.nextInt(phrases.size)]
        }

        val phrases = listOf(
            "แจ้งเตือน ชั่วโมงอิน สะสมได้ $have แล้ว ยังขาดอีก $need",
            "แจ้งเตือน ตอนนี้ ชั่วโมงอิน ไปแล้ว $have เหลืออีก $need",
            "แจ้งเตือน ชั่วโมงอิน ได้ $have แล้ว อีก $need ก็ครบ",
            "แจ้งเตือน ทำชั่วโมงอิน มา $have แล้ว ยังเหลือ $need อีกนะ"
        )
        return phrases[rng.nextInt(phrases.size)]
    }

    fun pickMiddaySummary(timer2AccumMs: Long, ctx: android.content.Context? = null, overrideMsg: String? = null): String {
        overrideMsg?.let { if (it.isNotBlank()) return it }
        val have = formatMsSpeech(timer2AccumMs)
        val needMs = (8 * 3_600_000L - timer2AccumMs).coerceAtLeast(0)
        val need = formatMsSpeech(needMs)
        return if (!hasEnoughTimeRemaining(needMs, ctx) && needMs > 0) {
            val remain = formatMsSpeech(remainingMinutesToday(ctx) * 60_000L)
            listOf(
                "แจ้งเตือน ช่วงเช้าจบแล้ว ชั่วโมงอินได้ $have แต่เหลือเวลาแค่ $remain ยังขาดอีก $need อาจไม่ทันนะ",
                "แจ้งเตือน หยุดพักเที่ยง ชั่วโมงอินได้ $have เหลือ $need แต่เวลาวันนี้เหลือ $remain ไม่แน่ว่าจะทัน",
                "แจ้งเตือน ครบช่วงเช้า ได้ $have แล้วต้องเก็บอีก $need แต่เหลือ $remain คงไม่พอ"
            )[rng.nextInt(3)]
        } else {
            listOf(
                "แจ้งเตือน ช่วงเช้าจบแล้ว ชั่วโมงอินได้ $have ยังขาดอีก $need ช่วงเย็นลุยต่อนะ อย่าให้พลาดล่ะ",
                "แจ้งเตือน หยุดพักเที่ยงได้แล้ว ชั่วโมงอินช่วงเช้าได้ $have เหลืออีก $need",
                "แจ้งเตือน ครบช่วงเช้าแล้ว รวมชั่วโมงอินได้ $have ยังขาด $need อีกนะ"
            )[rng.nextInt(3)]
        }
    }
}