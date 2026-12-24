package ru.kopchan.cardloyal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Экспорт карт наружу: JSON-файл, PNG-изображения и ссылка-приглашение.
 *
 * Изображение карты повторяет диалог показа: окно цвета карты со скруглёнными
 * углами на прозрачном фоне, внутри — название, код на белой подложке, полоса
 * RAW-данных и строка об использовании. Такую картинку можно отправить
 * в мессенджер или сохранить в папку.
 */
object CardShare {

    private const val TAG = "CardShare"
    private const val MIME_JSON = "application/json"
    private const val MIME_PNG = "image/png"

    private const val IMAGE_WIDTH = 1000f
    private const val OUTER_PADDING = 48f
    private const val DIALOG_RADIUS = 44f
    private const val CODE_BOX_RADIUS = 22f

    /** Временная папка обмена: файлы живут до очистки кэша системой. */
    private fun sharedDir(context: Context): File =
        File(context.cacheDir, "shared").apply { mkdirs() }

    private fun authority(context: Context): String = context.packageName + ".fileprovider"

    /** JSON-файл во временной папке (общий доступ через FileProvider). */
    fun jsonUri(context: Context, cards: List<LoyaltyCard>): Uri {
        val file = File(sharedDir(context), "cardloyal-cards.json")
        file.writeText(CardExport.toJson(cards), Charsets.UTF_8)
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    /** «Поделиться» JSON-файлом: мессенджеры, почта, сохранение в файл. */
    fun shareJson(context: Context, cards: List<LoyaltyCard>) {
        val uri = jsonUri(context, cards)
        val subject = if (cards.size == 1) "Карта ${cards.first().name}" else "Карты CardLoyal"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_JSON
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launchChooser(context, intent)
    }

    /** JSON в буфер обмена — для вставки в чат или текстовый файл. */
    fun copyJson(context: Context, cards: List<LoyaltyCard>) {
        copyText(context, CardExport.toJson(cards), "Карты CardLoyal")
        toast(context, "JSON скопирован в буфер")
    }

    /** Имя JSON-файла для системного «Сохранить файлом». */
    fun jsonFileName(cards: List<LoyaltyCard>): String =
        if (cards.size == 1) {
            "${safeBaseName(cards.first().name)}.json"
        } else {
            "cardloyal-cards.json"
        }

    /** Запись JSON в выбранный пользователем документ. */
    fun saveJsonToUri(context: Context, cards: List<LoyaltyCard>, uri: Uri): Boolean = try {
        val stream = context.contentResolver.openOutputStream(uri) ?: return false
        stream.use { it.write(CardExport.toJson(cards).toByteArray(Charsets.UTF_8)) }
        true
    } catch (e: Exception) {
        Log.w(TAG, "Не удалось сохранить JSON", e)
        false
    }

    fun copyText(context: Context, text: String, label: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /** PNG-файлы карт во временной папке. Дорого: вызывать вне главного потока. */
    fun imageUris(context: Context, cards: List<LoyaltyCard>): List<Uri> {
        val dir = sharedDir(context)
        val names = fileNames(cards)
        val uris = ArrayList<Uri>(cards.size)
        cards.forEachIndexed { index, card ->
            val file = File(dir, names[index])
            val bitmap = renderCardImage(context, card)
            try {
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } finally {
                bitmap.recycle()
            }
            uris += FileProvider.getUriForFile(context, authority(context), file)
        }
        return uris
    }

    /** Отправить готовые файлы в мессенджер/почту. */
    fun shareFiles(context: Context, uris: List<Uri>, mimeType: String, subject: String) {
        if (uris.isEmpty()) return
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                this.type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                this.type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        intent.putExtra(Intent.EXTRA_SUBJECT, subject)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchChooser(context, intent)
    }

    /** Сохранить PNG в выбранную пользователем папку. Возвращает число файлов. */
    fun saveImagesToFolder(context: Context, cards: List<LoyaltyCard>, treeUri: Uri): Int {
        val resolver = context.contentResolver
        val names = fileNames(cards)
        var saved = 0
        cards.forEachIndexed { index, card ->
            val bitmap = renderCardImage(context, card)
            try {
                val doc = createPngDocument(resolver, treeUri, names[index])
                if (doc == null) {
                    Log.w(TAG, "Не удалось создать файл ${names[index]}")
                    return@forEachIndexed
                }
                resolver.openOutputStream(doc)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                saved++
            } catch (e: Exception) {
                // Один файл не записался — остальные всё равно сохраняем.
                Log.w(TAG, "Не удалось сохранить ${names[index]}", e)
            } finally {
                bitmap.recycle()
            }
        }
        return saved
    }

    /**
     * Создание PNG-документа в дереве SAF. Провайдеры по-разному понимают
     * «родительский документ»: пробуем документ корня дерева, затем само дерево.
     */
    private fun createPngDocument(
        resolver: android.content.ContentResolver,
        treeUri: Uri,
        displayName: String,
    ): Uri? {
        val rootDocument = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
        }.getOrNull()
        val parents = listOfNotNull(rootDocument, treeUri).distinct()
        parents.forEach { parent ->
            val doc = runCatching {
                DocumentsContract.createDocument(resolver, parent, MIME_PNG, displayName)
            }.onFailure { Log.w(TAG, "createDocument($parent) не удался", it) }.getOrNull()
            if (doc != null) return doc
        }
        return null
    }

    /** Ссылка-приглашение: JSON прямо в URL, без сервера. */
    fun shareLink(context: Context, cards: List<LoyaltyCard>) {
        val link = CardExport.deeplink(cards)
        val subject = if (cards.size == 1) "Карта ${cards.first().name}" else "Карты CardLoyal"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, link)
            putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        launchChooser(context, intent)
    }

    fun copyLink(context: Context, cards: List<LoyaltyCard>) {
        copyText(context, CardExport.deeplink(cards), "Ссылка CardLoyal")
        toast(context, "Ссылка скопирована в буфер")
    }

    private fun launchChooser(context: Context, intent: Intent) {
        val chooser = Intent.createChooser(intent, "Поделиться картами CardLoyal")
        runCatching { context.startActivity(chooser) }
            .onFailure { toast(context, "Не нашлось приложения для отправки") }
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    /** Имена файлов без запрещённых символов, уникальные в рамках пачки. */
    private fun fileNames(cards: List<LoyaltyCard>): List<String> {
        val used = mutableSetOf<String>()
        return cards.map { card ->
            val base = safeBaseName(card.name)
            var name = "$base.png"
            var suffix = 2
            while (!used.add(name.lowercase())) {
                name = "$base-$suffix.png"
                suffix++
            }
            name
        }
    }

    /** Имя карты как имя файла: без запрещённых символов, не длиннее 40. */
    private fun safeBaseName(name: String): String =
        name.trim()
            .ifEmpty { "card" }
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            .take(40)
            .trim()
            .ifEmpty { "card" }

    /** Отрисовка карты в PNG: диалог на прозрачном фоне. */
    fun renderCardImage(context: Context, card: LoyaltyCard): Bitmap {
        val codeBitmap = CodeRenderer.render(card.code, card.format, card.qr)
        try {
            val width = IMAGE_WIDTH
            val contentWidth = width - OUTER_PADDING * 2
            val fg = textColorFor(card.colorArgb)
            // Тот же JetBrains Mono, что в диалоге показа: у нуля точка внутри,
            // поэтому 0 не путается с O.
            val monoTypeface = ResourcesCompat.getFont(context, R.font.jetbrains_mono_bold)
                ?: Typeface.MONOSPACE

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 52f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                color = fg
            }
            val titleLines = wrapText(card.name.ifBlank { "Карта" }, titlePaint, contentWidth, 2)
            val titleLineHeight = 62f

            val rawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 36f
                typeface = monoTypeface
                textAlign = Paint.Align.CENTER
                color = fg
            }
            val rawLineHeight = 46f
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 26f
                textAlign = Paint.Align.CENTER
                color = fg
            }
            val labelHeight = 36f
            // Код-запасной вариант внутри белой плашки — тёмным по белому.
            val codeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 30f
                typeface = monoTypeface
                textAlign = Paint.Align.CENTER
                color = 0xFF000000.toInt()
            }

            val isQrCode = card.format == "QR_CODE"
            var codePaddingX = 40f
            var codePaddingY = 40f
            var codePanelWidth = contentWidth
            var codeDrawWidth = 0f
            var codeDrawHeight = 0f
            var codeLines = emptyList<String>()
            if (codeBitmap != null) {
                if (isQrCode) {
                    // QR занимает ~2/3 ширины, а белая подложка — сам код плюс
                    // тихая зона в 1 модуль; модуль тем крупнее, чем ниже версия.
                    val qrSize = contentWidth * 0.66f
                    val dimension = card.qr?.dimension ?: 21
                    val padding = qrSize / dimension
                    codePaddingX = padding
                    codePaddingY = padding
                    codeDrawWidth = qrSize
                    codeDrawHeight = qrSize
                    codePanelWidth = qrSize + padding * 2
                } else {
                    // Штрих-коду полосы по бокам нужны заметно шире, чем сверху.
                    codePaddingX = 120f
                    codePaddingY = 40f
                    val availableWidth = contentWidth - codePaddingX * 2
                    val availableHeight = contentWidth - codePaddingY * 2
                    val scale = min(
                        availableWidth / codeBitmap.width,
                        availableHeight / codeBitmap.height,
                    )
                    codeDrawWidth = codeBitmap.width * scale
                    codeDrawHeight = codeBitmap.height * scale
                }
            } else {
                codeLines = wrapText(card.displayValue, codeTextPaint, contentWidth - 40f, 6)
                codeDrawHeight = labelHeight + codeLines.size * rawLineHeight + 8f
            }
            val codeBoxHeight = codeDrawHeight + codePaddingY * 2

            val rawLines = if (codeBitmap != null) {
                wrapText(card.displayValue, rawPaint, contentWidth - 40f, 2)
            } else {
                emptyList()
            }
            val rawBoxHeight = if (rawLines.isEmpty()) 0f else rawLines.size * rawLineHeight
            val rawGap = 20f
            val rawBlockHeight = if (rawLines.isEmpty()) 0f else rawGap + labelHeight + rawBoxHeight

            // Белая плашка кода — по центру карточки по вертикали: снизу
            // остаётся место под RAW-значение, поэтому нижнее поле меньше
            // верхнего (в котором лежит заголовок) ровно на высоту RAW.
            val titleBlock = titleLines.size * titleLineHeight + 28f
            val verticalFrame = OUTER_PADDING + titleBlock
            val height = verticalFrame +
                    codeBoxHeight +
                    rawBlockHeight +
                    (verticalFrame - rawBlockHeight).coerceAtLeast(OUTER_PADDING)

            val bitmap = Bitmap.createBitmap(
                width.toInt(),
                height.toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bitmap)
            val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = card.colorArgb.toInt() }
            canvas.drawRoundRect(0f, 0f, width, height, DIALOG_RADIUS, DIALOG_RADIUS, background)

            var y = OUTER_PADDING
            val titleMetrics = titlePaint.fontMetrics
            val titleBaselineOffset =
                (titleLineHeight - (titleMetrics.descent - titleMetrics.ascent)) / 2f -
                        titleMetrics.ascent
            titleLines.forEach { line ->
                canvas.drawText(line, width / 2f, y + titleBaselineOffset, titlePaint)
                y += titleLineHeight
            }
            y += 28f

            val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
            val codeBoxLeft = (width - codePanelWidth) / 2f
            canvas.drawRoundRect(
                codeBoxLeft,
                y,
                codeBoxLeft + codePanelWidth,
                y + codeBoxHeight,
                CODE_BOX_RADIUS,
                CODE_BOX_RADIUS,
                white,
            )
            if (codeBitmap != null) {
                val left = (width - codeDrawWidth) / 2f
                val top = y + (codeBoxHeight - codeDrawHeight) / 2f
                canvas.drawBitmap(
                    codeBitmap,
                    null,
                    android.graphics.RectF(left, top, left + codeDrawWidth, top + codeDrawHeight),
                    null,
                )
            } else {
                labelPaint.color = codeTextPaint.color
                canvas.drawText(card.displayLabel, width / 2f, y + codePaddingY - labelPaint.ascent(), labelPaint)
                val metrics = codeTextPaint.fontMetrics
                var lineY = y + codePaddingY + labelHeight + (rawLineHeight - (metrics.descent - metrics.ascent)) / 2f -
                        metrics.ascent
                codeLines.forEach { line ->
                    canvas.drawText(line, width / 2f, lineY, codeTextPaint)
                    lineY += rawLineHeight
                }
            }
            y += codeBoxHeight

            if (rawLines.isNotEmpty()) {
                y += rawGap
                canvas.drawText(card.displayLabel, width / 2f, y - labelPaint.ascent(), labelPaint)
                y += labelHeight
                // Без белой подложки: значение печатается по цвету карты.
                val metrics = rawPaint.fontMetrics
                var lineY = y +
                        (rawLineHeight - (metrics.descent - metrics.ascent)) / 2f -
                        metrics.ascent
                rawLines.forEach { line ->
                    canvas.drawText(line, width / 2f, lineY, rawPaint)
                    lineY += rawLineHeight
                }
                y += rawBoxHeight
            }

            return bitmap
        } finally {
            codeBitmap?.recycle()
        }
    }

    /**
     * Перенос текста по словам с многоточием в последней строке.
     * [maxLines] ограничивает высоту, [maxWidth] — ширину.
     */
    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        if (text.isEmpty() || maxLines <= 0) return emptyList()
        val lines = mutableListOf<String>()
        var remaining = text
        while (remaining.isNotEmpty() && lines.size < maxLines) {
            val count = paint.breakText(remaining, true, maxWidth, null)
            if (count <= 0) break
            if (count >= remaining.length) {
                lines += remaining
                remaining = ""
                break
            }
            val slice = remaining.substring(0, count)
            val space = slice.lastIndexOf(' ')
            val take = if (space > 0) space else count
            lines += remaining.substring(0, take).trimEnd()
            remaining = remaining.substring(take).trimStart()
        }
        if (remaining.isNotEmpty() && lines.isNotEmpty()) {
            var last = lines.last() + "…"
            while (last.length > 1 && paint.measureText(last) > maxWidth) {
                last = last.dropLast(2) + "…"
            }
            lines[lines.lastIndex] = last
        }
        return lines
    }
}
