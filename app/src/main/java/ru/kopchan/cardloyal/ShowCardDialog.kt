package ru.kopchan.cardloyal

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import ru.kopchan.cardloyal.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Моноширинный шрифт для RAW-кода: ноль с точкой, чтобы 0 не путался с O
 * (JetBrains Mono, лицензия SIL OFL 1.1 — текст лицензии в res/font).
 */
private val RawCodeFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/**
 * Диалог показа карты: крупный штрих-код или QR-код для кассира.
 * Окно окрашивается в цвет карты, а яркость экрана выводится на максимум,
 * чтобы код гарантированно считался.
 */
@Composable
fun ShowCardDialog(
    card: LoyaltyCard,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
) {
    val context = LocalContext.current
    val background = Color(card.colorArgb)
    val foreground = Color(textColorFor(card.colorArgb).toLong())
    val bitmap: Bitmap? = remember(card.code, card.format, card.qr) {
        CodeRenderer.render(card.code, card.format, card.qr)
    }

    // Максимальная яркость, пока окно открыто; при закрытии — как было
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        val original = window?.attributes?.screenBrightness
        window?.let {
            it.attributes = it.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            }
        }
        onDispose {
            window?.let {
                it.attributes = it.attributes.apply {
                    // -1f — вернуть управление яркостью системе
                    screenBrightness = original ?: -1f
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = background,
        titleContentColor = foreground,
        textContentColor = foreground,
        title = {
            Text(
                text = card.name,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Код всегда тёмный на белом — так его уверенно сканируют
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Код карты ${card.name}",
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White, RoundedCornerShape(12.dp))
                            .padding(8.dp),
                    )
                } else {
                    Text(
                        text = card.code,
                        fontFamily = RawCodeFontFamily,
                        color = Color.Black,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White, RoundedCornerShape(12.dp))
                            .padding(16.dp),
                    )
                }
                // RAW-код отдельной белой полосой под кодом (#105):
                // кассиру видно значение, даже если сканер не считает код
                if (bitmap != null) {
                    Text(
                        text = card.code,
                        fontFamily = RawCodeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                        color = Color.Black,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .background(Color.White, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Покажите код кассиру",
                    style = MaterialTheme.typography.bodyMedium,
                    color = foreground.copy(alpha = 0.85f),
                )
                Text(
                    text = "Использований: ${card.usageCount}",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            // Карандаш и «поделиться» — у левого края, «Готово» — у правого,
            // на одном уровне.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Редактировать карту",
                        tint = foreground,
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Поделиться картой",
                        tint = foreground,
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text("Готово", color = foreground)
                }
            }
        },
    )
}

/** Поиск Activity из произвольного Context (в т.ч. из контекста диалога). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}