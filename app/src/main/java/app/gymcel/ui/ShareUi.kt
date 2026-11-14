package app.gymcel.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.AppState
import app.gymcel.domain.Logic
import app.gymcel.domain.ShareCodec
import app.gymcel.domain.byId
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.delay

// ---------------- Share ----------------

@Composable
fun ShareSheet(s: AppState, d: Dispatch) {
    val r = s.library.workouts.firstOrNull { it.id == s.ui.share } ?: return
    val ctx = LocalContext.current
    val message = remember(r, s.library.settings.unit) { ShareCodec.message(r, s.library.settings.unit) }
    val code = remember(r) { ShareCodec.encode(ShareCodec.fromRoutine(r)) }
    val qr = remember(code) { runCatching { qrMatrix(code) }.getOrNull() }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(2000); copied = false } }

    Sheet("Share routine", { d { Logic.closeShare(it) } }, null, 0.92f) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = bottomGap()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(r.name, style = ts(18, C.text, W5), maxLines = 1, ellipsis = true)
                Text("${r.exercises.size} exercises · ${r.exercises.sumOf { app.gymcel.domain.countSets(it.sets, { x -> x.side }) }} sets", style = ts(13, C.muted))
            }
            if (qr != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f).background(Color.White, R14).padding(14.dp)) {
                        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
                            val n = qr.width
                            val cell = size.width / n
                            for (y in 0 until n) for (x in 0 until n) if (qr[x, y]) {
                                drawRect(Color(0xFF161826), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                            }
                        }
                    }
                }
                Text("In person: your friend opens Gymcel → Routines → Import → Scan QR code.", style = ts(13, C.muted, lineHeight = 19.5.sp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Send as message", R.drawable.ph_paper_plane_tilt, {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message).putExtra(Intent.EXTRA_SUBJECT, r.name)
                    runCatching { ctx.startActivity(Intent.createChooser(send, "Share “${r.name}”")) }
                })
                SecondaryButton(if (copied) "Copied" else "Copy message", R.drawable.ph_copy, Modifier.fillMaxWidth()) {
                    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(r.name, message))
                    copied = true
                }
            }
        }
    }
}

private fun qrMatrix(text: String): BitMatrix =
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 0))

// ---------------- Import ----------------

@Composable
fun ImportSheet(s: AppState, d: Dispatch) {
    val im = s.ui.importing ?: return
    val ctx = LocalContext.current
    var scanError by remember { mutableStateOf<String?>(null) }
    val p = im.preview

    Sheet("Import routine", { d { Logic.closeImport(it) } }, null, 0.92f) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = bottomGap()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (p != null) {
                Column(
                    Modifier.fillMaxWidth().background(C.card, R14).border(line(C.accentDeep), R14).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(p.n, style = ts(18, C.text, W5))
                        Text("${p.e.size} exercises · ${p.e.sumOf { it.s.size }} sets", style = ts(12, C.muted))
                    }
                    p.e.forEach { e ->
                        val known = byId(e.x).takeIf { it.name != e.x }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${e.s.size}×", style = ts(13, C.muted, tnum = true))
                            Text(known?.name ?: e.d?.n ?: e.x, Modifier.weight(1f), style = ts(14, C.text2), maxLines = 1, ellipsis = true)
                            if (known == null && e.d != null) Badge("New", C.tint, C.accent3)
                        }
                    }
                }
                if (p.e.any { byId(it.x).name == it.x && it.d != null }) {
                    Text("Exercises marked New aren’t on your phone yet and will be added to your exercises.", style = ts(12, C.muted, lineHeight = 18.sp))
                }
                PrimaryButton("Add to routines", R.drawable.ph_plus, { d { Logic.confirmImport(it) } })
                SecondaryButton("Import something else", R.drawable.ph_x, Modifier.fillMaxWidth()) { d { Logic.setImportText(it, "") } }
            } else {
                Text("Paste the message your friend sent you, or scan the QR code on their phone.", style = ts(14, C.text3, lineHeight = 21.sp))
                PrimaryButton("Paste from clipboard", R.drawable.ph_clipboard_text, {
                    val text = readClipboard(ctx)
                    scanError = if (text.isBlank()) "Your clipboard is empty. Copy your friend’s message first." else null
                    if (text.isNotBlank()) d { Logic.setImportText(it, text) }
                })
                SecondaryButton("Scan QR code", R.drawable.ph_scan, Modifier.fillMaxWidth()) {
                    scanError = null
                    runCatching {
                        val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                        GmsBarcodeScanning.getClient(ctx, opts).startScan()
                            .addOnSuccessListener { b ->
                                val text = b.rawValue.orEmpty()
                                if (ShareCodec.hasCode(text)) d { Logic.setImportText(it, text) } else scanError = "That QR code isn’t a Gymcel routine."
                            }
                            .addOnFailureListener { scanError = "The scanner isn’t available on this phone. Ask your friend to send the routine as a message instead." }
                    }.onFailure { scanError = "The scanner isn’t available on this phone. Ask your friend to send the routine as a message instead." }
                }
                val err = im.error ?: scanError
                if (err != null) Text(err, style = ts(13, C.accent2, lineHeight = 19.5.sp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("OR PASTE IT HERE", style = Eyebrow)
                    Input(
                        im.text.trim(), { v -> d { Logic.setImportText(it, v) } },
                        Modifier.fillMaxWidth().heightIn(min = 90.dp).background(C.bg, R8).border(line(), R8).padding(12.dp),
                        style = ts(13, C.text), placeholder = "Message with a GYMCEL1: code", align = Alignment.TopStart, singleLine = false,
                    )
                }
            }
        }
    }
}

private fun readClipboard(ctx: Context): String = runCatching {
    ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
}.getOrNull().orEmpty()
