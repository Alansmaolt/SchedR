package com.schedule.rachelding.data

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** 仅用于兼容学校既有表单编码，应用内保存数据另用 Android Keystore。 */
internal object KingoCodec {
    private val pc1 = intArrayOf(
        57,49,41,33,25,17,9,1,58,50,42,34,26,18,10,2,59,51,43,35,27,19,11,3,60,52,44,36,
        63,55,47,39,31,23,15,7,62,54,46,38,30,22,14,6,61,53,45,37,29,21,13,5,28,20,12,4
    )

    // 将学校自定义的初始置换换算为 JCA 使用的标准排列。
    private fun keyBlock(chars: String): ByteArray {
        val bytes = chars.padEnd(4, '\u0000').toByteArray(Charsets.UTF_16BE)
        val key = ByteArray(8)
        pc1.forEachIndexed { i, position ->
            val bit = (bytes[7 - i % 8].toInt() ushr (7 - i / 8)) and 1
            val target = position - 1
            key[target / 8] = (key[target / 8].toInt() or (bit shl (7 - target % 8))).toByte()
        }
        return key
    }

    fun encode(input: String, key: String): String {
        require(key.isNotBlank())
        if (input.isEmpty()) return ""
        var bytes = input.padEnd((input.length+3)/4*4, '\u0000').toByteArray(Charsets.UTF_16BE)
        for (part in key.chunked(4)) {
            val cipher = Cipher.getInstance("DES/ECB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(keyBlock(part),"DES"))
            bytes = cipher.doFinal(bytes)
        }
        return bytes.joinToString("") { "%02X".format(it) }
    }
}
