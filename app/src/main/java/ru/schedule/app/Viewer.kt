package ru.schedule.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun openExternal(ctx: Context, att: Att, file: File) {
    try {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, att.mime.ifBlank { "*/*" })
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, att.name))
    } catch (e: Exception) {
        toast(ctx, "Нет приложения, которое может открыть этот файл")
    }
}

/** 1 — картинка, 2 — PDF, 3 — текст, 0 — остальное (открывается во внешнем приложении). */
private fun kindOf(att: Att): Int {
    val n = att.name.lowercase()
    val m = att.mime.lowercase()
    return when {
        m.startsWith("image/") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") ||
            n.endsWith(".webp") || n.endsWith(".gif") -> 1
        m == "application/pdf" || n.endsWith(".pdf") -> 2
        m.startsWith("text/") || n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".csv") -> 3
        else -> 0
    }
}

@Composable
fun AttachmentViewer(att: Att, file: File, onDownload: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Text(
                    att.name,
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    maxLines = 2,
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDownload) { Text("Скачать") }
                    TextButton(onClick = { openExternal(ctx, att, file) }) { Text("Открыть в…") }
                    TextButton(onClick = onClose) { Text("Закрыть") }
                }
                when (kindOf(att)) {
                    1 -> ImageBody(file)
                    2 -> PdfBody(file)
                    3 -> TextBody(file)
                    else -> Column(Modifier.padding(16.dp)) {
                        Text("Этот тип файла нельзя показать внутри приложения. Нажмите «Открыть в…» или «Скачать».")
                    }
                }
            }
        }
    }
}

private fun decodeSampled(f: File, max: Int): Bitmap? {
    val bounds = BitmapFactory.Options()
    bounds.inJustDecodeBounds = true
    BitmapFactory.decodeFile(f.path, bounds)
    var s = 1
    while (bounds.outWidth / s > max || bounds.outHeight / s > max) s *= 2
    val opts = BitmapFactory.Options()
    opts.inSampleSize = s
    return BitmapFactory.decodeFile(f.path, opts)
}

@Composable
private fun ImageBody(file: File) {
    val state by produceState<Pair<Boolean, Bitmap?>>(false to null, file) {
        value = true to withContext(Dispatchers.IO) { decodeSampled(file, 2048) }
    }
    val bmp = state.second
    when {
        !state.first -> Text("Загрузка…", Modifier.padding(16.dp))
        bmp == null -> Text("Не удалось открыть изображение", Modifier.padding(16.dp))
        else -> Image(
            bmp.asImageBitmap(), null,
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            contentScale = ContentScale.FillWidth,
        )
    }
}

private fun renderPdfPage(r: PdfRenderer, i: Int): Bitmap? = try {
    val page = r.openPage(i)
    try {
        val w = 1080
        val h = (w.toFloat() * page.height / page.width).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        b.eraseColor(android.graphics.Color.WHITE)
        page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        b
    } finally {
        page.close()
    }
} catch (e: Exception) {
    null
}

@Composable
private fun PdfBody(file: File) {
    val renderer = remember(file) {
        try {
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
        } catch (e: Exception) {
            null
        }
    }
    DisposableEffect(renderer) {
        onDispose { try { renderer?.close() } catch (e: Exception) { } }
    }
    if (renderer == null) {
        Text("Не удалось открыть PDF", Modifier.padding(16.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(renderer.pageCount) { i -> PdfPage(renderer, i) }
    }
}

@Composable
private fun PdfPage(r: PdfRenderer, i: Int) {
    val bmp by produceState<Bitmap?>(null, r, i) {
        value = withContext(Dispatchers.IO) { synchronized(r) { renderPdfPage(r, i) } }
    }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
    } else {
        Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) { Text("…") }
    }
}

@Composable
private fun TextBody(file: File) {
    val text by produceState("Загрузка…", file) {
        value = withContext(Dispatchers.IO) {
            try {
                file.bufferedReader().use { it.readText().take(200_000) }
            } catch (e: Exception) {
                "Не удалось прочитать файл"
            }
        }
    }
    Text(text, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp))
}
