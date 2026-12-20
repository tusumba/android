package com.example.tusumba.ui.tickets

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.tusumba.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun encodeTicketQr(code: String, size: Int) =
    QRCodeWriter()
        .encode(
            code,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"),
        )

@Composable
internal fun TicketQrCode(code: String) =
    key(code) {
        val result by
            produceState<Result<ImageBitmap>?>(null) {
                value =
                    withContext(Dispatchers.Default) {
                        try {
                            val matrix = encodeTicketQr(code, 768)
                            val pixels =
                                IntArray(matrix.width * matrix.height) { index ->
                                    if (matrix[index % matrix.width, index / matrix.width])
                                        0xFF000000.toInt()
                                    else 0xFFFFFFFF.toInt()
                                }
                            Result.success(
                                Bitmap.createBitmap(
                                        pixels,
                                        matrix.width,
                                        matrix.height,
                                        Bitmap.Config.ARGB_8888,
                                    )
                                    .asImageBitmap()
                            )
                        } catch (error: WriterException) {
                            Result.failure(error)
                        } catch (error: IllegalArgumentException) {
                            Result.failure(error)
                        }
                    }
            }
        val bitmap = result?.getOrNull()
        if (bitmap != null) {
            Image(
                bitmap,
                contentDescription = stringResource(R.string.my_ticket_qr_description),
                modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth(),
            )
        } else if (result?.isFailure == true) {
            Text(stringResource(R.string.my_ticket_qr_error))
        }
    }
