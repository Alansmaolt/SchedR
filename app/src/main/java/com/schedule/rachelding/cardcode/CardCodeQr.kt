package com.schedule.rachelding.cardcode

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * 认证码二维码渲染。
 *
 * 认证码是 20 位纯数字，扫码机读二维码；一维 Code128 太窄扫不动，
 * 所以这里单独用 zxing 的 QRCodeWriter（项目已带 com.google.zxing:core）。
 * 码不缓存到磁盘，只在内存里留最近一张。
 */
object CardCodeQr {

    private var lastContent: String = ""
    private var lastBitmap: Bitmap? = null

    fun render(content: String, size: Int = 640): Bitmap? {
        if (content.isBlank()) return null
        if (content == lastContent) return lastBitmap
        return runCatching {
            // 官方用 vue-qr，correctLevel=H(30%)；但 margin 必须留 4 个模块的静区，
            // 磁条/闸机摄像头靠静区定位，margin=0 会直接扫不出来（2026-12-11 实测踩到）。
            val hints = mapOf(
                EncodeHintType.MARGIN to 4,
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
            val pixels = IntArray(size * size)
            for (y in 0 until size) {
                val rowOffset = y * size
                for (x in 0 until size) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size)
            lastContent = content
            lastBitmap = bmp
            bmp
        }.getOrNull()
    }
}
