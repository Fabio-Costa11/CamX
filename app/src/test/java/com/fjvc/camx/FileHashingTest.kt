package com.fjvc.camx

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Vetores de teste do NIST (FIPS 180-2) para o SHA-256. */
class FileHashingTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun emptyFile() {
        val file = tmp.newFile("vazio.bin")
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha256Hex(file))
    }

    @Test
    fun abc() {
        val file = tmp.newFile("abc.txt").apply { writeBytes("abc".toByteArray(Charsets.US_ASCII)) }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex(file))
    }

    @Test
    fun oneMillionA_spansSeveralBuffers() {
        // 1 000 000 bytes: mais de 15 leituras do buffer de 64 KiB, a última incompleta.
        val file = tmp.newFile("milhao.bin").apply { writeBytes(ByteArray(1_000_000) { 'a'.code.toByte() }) }
        assertEquals("cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", sha256Hex(file))
    }
}
