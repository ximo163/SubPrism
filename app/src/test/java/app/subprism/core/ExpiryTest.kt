package app.subprism.core

import app.subprism.core.Expiry.Level
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExpiryTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val now = at("2026-12-30T20:00:00")
    private fun of(text: String) = Expiry.of(at(text), now, zone)!!.let { it.text to it.level }

    @Test fun `wording and urgency`() {
        assertEquals("已到期" to Level.URGENT, of("2026-12-30T19:59:00"))
        assertEquals("今天到期" to Level.URGENT, of("2026-12-30T23:59:00"))
        assertEquals("按日期算，不按 24 小时", "明天到期" to Level.URGENT, of("2026-12-31T00:01:00"))
        assertEquals("3 天后到期" to Level.URGENT, of("2027-01-02T08:00:00"))
        assertEquals("7 天后到期" to Level.SOON, of("2027-01-06T08:00:00"))
        assertEquals("8 天后到期" to Level.NORMAL, of("2027-01-07T08:00:00"))
        assertEquals("跨年必须带年份", "2027年3月到期" to Level.NORMAL, of("2027-03-30T08:00:00"))
        assertEquals("2028年3月到期" to Level.NORMAL, of("2028-03-30T08:00:00"))
        assertEquals("8月20日到期", Expiry.of(at("2026-08-20T08:00:00"), at("2026-05-01T08:00:00"), zone)!!.text)
        assertNull(Expiry.of(0, now, zone))
    }
}
