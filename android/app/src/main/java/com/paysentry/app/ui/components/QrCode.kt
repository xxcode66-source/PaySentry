package com.paysentry.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Renders a WalletConnect pairing URI (`wc:…`) as a QR code the user scans
 * with their wallet app. Dark wood-brown modules on white, matching the
 * light theme. Rendered once per URI (remember) — the 512×512 bitmap is
 * built with a single [Bitmap.setPixels] call.
 */
@Composable
fun QrCodeImage(uri: String, modifier: Modifier = Modifier) {
    val bitmap = remember(uri) {
        val size = 512
        val matrix = QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { i ->
            if (matrix[i % size, i / size]) 0xFF2B1A0C.toInt() else 0xFFFFFFFF.toInt()
        }
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "WalletConnect pairing QR code",
        modifier = modifier,
    )
}
