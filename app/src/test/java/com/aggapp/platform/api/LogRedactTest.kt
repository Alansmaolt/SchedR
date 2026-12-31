package com.aggapp.platform.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 日志脱敏规则单测。
 *
 * 关注两件事：
 *  1. 凭据类字段的值不能以明文出现在输出里；
 *  2. 非敏感字段、结构、键名必须原样保留 —— 日志还得能拿来排查问题。
 */
class LogRedactTest {

    @Test
    fun `form password is masked`() {
        val out = LogRedact.redact("password=Abc12345&username=13800138000")
        assertFalse(out.contains("Abc12345"))
        assertTrue(out.contains("password=***"))
        // 非敏感字段保留原值
        assertTrue(out.contains("username=13800138000"))
    }

    @Test
    fun `query token and ticket are masked`() {
        val out = LogRedact.redact(
            "https://mooc1-api.chaoxing.com/api?token=abcdef123456&ticket=xyz789&page=2"
        )
        assertFalse(out.contains("abcdef123456"))
        assertFalse(out.contains("xyz789"))
        assertTrue(out.contains("token=***"))
        assertTrue(out.contains("ticket=***"))
        assertTrue(out.contains("page=2"))
    }

    @Test
    fun `json string credentials are masked`() {
        val out = LogRedact.redact(
            """{"success":true,"smsToken":"9f8e7d6c5b","pt_key":"pt_key_value","msg":"ok"}"""
        )
        assertFalse(out.contains("9f8e7d6c5b"))
        assertFalse(out.contains("pt_key_value"))
        assertTrue(out.contains("\"smsToken\":\"***\""))
        assertTrue(out.contains("\"success\":true"))
    }

    @Test
    fun `json numeric sms code is masked but short flags are kept`() {
        val out = LogRedact.redact("""{"smsCode":123456,"status":1}""")
        assertFalse(out.contains("123456"))
        assertTrue(out.contains("\"smsCode\":***"))
        assertTrue(out.contains("\"status\":1"))
    }

    @Test
    fun `cookie headers are masked whole`() {
        val out = LogRedact.redact("Set-Cookie: SSID=abc123; Path=/; HttpOnly")
        assertFalse(out.contains("abc123"))
        assertTrue(out.startsWith("Set-Cookie: ***"))

        val out2 = LogRedact.redact("Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig")
        assertFalse(out2.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue(out2.startsWith("Authorization: ***"))
    }

    @Test
    fun `cookie key value pairs are masked`() {
        val out = LogRedact.redact("pt_key=AAJk1234abcd; pt_pin=jd_user_01;")
        assertFalse(out.contains("AAJk1234abcd"))
        assertTrue(out.contains("pt_key=***"))
        assertFalse(out.contains("jd_user_01"))
    }

    @Test
    fun `sensitive key matching is case and separator insensitive`() {
        assertTrue(LogRedact.isSensitive("Access_Token"))
        assertTrue(LogRedact.isSensitive("X-Auth-Token"))
        assertTrue(LogRedact.isSensitive("passWord"))
        assertTrue(LogRedact.isSensitive("captcha"))
        assertFalse(LogRedact.isSensitive("code"))
        assertFalse(LogRedact.isSensitive("courseName"))
        assertFalse(LogRedact.isSensitive(""))
    }

    @Test
    fun `redact is idempotent and preserves plain text`() {
        val once = LogRedact.redact("POST /login password=secret123 status=200")
        val twice = LogRedact.redact(once)
        assertEquals(once, twice)
        assertTrue(once.contains("POST /login"))
        assertTrue(once.contains("status=200"))
    }

    @Test
    fun `empty and non sensitive text unchanged`() {
        assertEquals("", LogRedact.redact(""))
        val plain = "==> GET https://example.com/api/v1/notices?page=1&size=20"
        assertEquals(plain, LogRedact.redact(plain))
    }
}
