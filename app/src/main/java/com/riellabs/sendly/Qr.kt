package com.riellabs.sendly

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.Camera
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import java.util.EnumMap

object Qr {
    fun buatBitmap(isi: String, ukuran: Int = 720): Bitmap {
        val matriks = QRCodeWriter().encode(isi, BarcodeFormat.QR_CODE, ukuran, ukuran)
        val bmp = Bitmap.createBitmap(ukuran, ukuran, Bitmap.Config.RGB_565)
        for (x in 0 until ukuran) for (y in 0 until ukuran)
            bmp.setPixel(x, y, if (matriks.get(x, y)) Color.BLACK else Color.WHITE)
        return bmp
    }
}

// Pemindai QR kamera belakang (Camera lama: cukup dan stabil di Android 11).
@Suppress("DEPRECATION")
class PandangPindai(ctx: Context, private val saatHasil: (String) -> Unit) : SurfaceView(ctx), SurfaceHolder.Callback {
    private var kamera: Camera? = null
    @Volatile private var sudah = false
    private val pembaca = MultiFormatReader().apply {
        setHints(EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
            put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
            put(DecodeHintType.TRY_HARDER, true)
        })
    }

    init { holder.addCallback(this) }

    override fun surfaceCreated(h: SurfaceHolder) {
        try {
            kamera = Camera.open().apply {
                setDisplayOrientation(90)
                setPreviewDisplay(h)
                val p = parameters
                val ukuran = p.supportedPreviewSizes.minByOrNull { kotlin.math.abs(it.width - 1280) }
                if (ukuran != null) p.setPreviewSize(ukuran.width, ukuran.height)
                val modeFokus = p.supportedFocusModes
                if (modeFokus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                    p.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                parameters = p
                setPreviewCallback { data, cam ->
                    if (sudah || data == null) return@setPreviewCallback
                    val s = cam.parameters.previewSize
                    try {
                        val sumber = PlanarYUVLuminanceSource(data, s.width, s.height, 0, 0, s.width, s.height, false)
                        val hasil = pembaca.decodeWithState(BinaryBitmap(HybridBinarizer(sumber)))
                        sudah = true
                        post { saatHasil(hasil.text) }
                    } catch (e: Exception) { /* belum ketemu, lanjut */ }
                }
                startPreview()
            }
        } catch (e: Exception) { /* kamera gagal: pengguna bisa pakai kode manual */ }
    }

    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {}
    override fun surfaceDestroyed(h: SurfaceHolder) { berhenti() }

    fun berhenti() {
        try { kamera?.setPreviewCallback(null); kamera?.stopPreview(); kamera?.release() } catch (e: Exception) {}
        kamera = null
    }
}
