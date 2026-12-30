package app.subprism.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** 到期时间的说法：近的说还有几天，远的说日期。[near] 表示 30 天内或已到期，此时 [text] 说的是天数而不是日期。 */
class Expiry(val text: String, val level: Level, val near: Boolean) {
    enum class Level { NORMAL, SOON, URGENT }

    companion object {
        /** [expireAt] 为 0 表示机场没给到期时间，返回 null。 */
        fun of(expireAt: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Expiry? {
            if (expireAt <= 0) return null
            if (expireAt <= now) return Expiry("已到期", Level.URGENT, near = true)
            fun day(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
            val today = day(now)
            val end = day(expireAt)
            val days = ChronoUnit.DAYS.between(today, end)
            val text = when {
                days == 0L -> "今天到期"
                days == 1L -> "明天到期"
                days <= 30 -> "$days 天后到期"
                end.year == today.year -> "${end.monthValue}月${end.dayOfMonth}日到期"
                else -> "${end.year}年${end.monthValue}月到期"
            }
            return Expiry(text, if (days <= 3) Level.URGENT else if (days <= 7) Level.SOON else Level.NORMAL, near = days <= 30)
        }
    }
}
