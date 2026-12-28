package com.campushub.service.quzhi.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QzxyCryptoTest {

    @Test
    fun password_isMd5Last10Upper() {
        // mypassword -> md5 34819d7beeabb9260a5c854bc85b3e44 -> 后 10 位大写（文档样例末尾少写了一位，以 linyu 源码为准）
        assertEquals("4BC85B3E44", QzxyCrypto.encryptPassword("mypassword"))
    }

    @Test
    fun smsSecret_matchesDocumentedSample() {
        // 文档样例：13800000000 -> 138 + 0000 + klcx
        assertEquals("18cd336d35b00ab76974f7052d6732a6", QzxyCrypto.smsSecret("13800000000"))
    }

    @Test
    fun authParams_hasBothTelephoneFields() {
        val session = QzxySession(
            loginCode = "code",
            userId = "1",
            accountId = "2",
            projectId = "3",
            telephone = "13800001111",
        )
        val fields = QzxyCrypto.authParams(session)
        assertEquals("13800001111", fields["telephone"])
        assertEquals(fields["telephone"], fields["telPhone"])
        assertEquals("android", fields["phoneSystem"])
        assertEquals("6.5.28", fields["version"])
        assertTrue(fields.containsKey("loginCode"))
    }
}
