package com.fjvc.camx

import java.io.File
import java.security.MessageDigest

/** SHA-256 do conteúdo do ficheiro, em hexadecimal minúsculo (o mesmo valor de `sha256sum` e `Get-FileHash`). */
fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
