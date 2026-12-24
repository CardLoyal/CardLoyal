package ru.kopchan.cardloyal

/** Одна серия кадров CameraX. Следующий кадр приходит после закрытия предыдущего. */
internal class QrFrames {
    private var code: String? = null
    private var attempts = 0
    private val frames = mutableListOf<QrInfo>()

    fun accept(value: String, qr: QrInfo?): ScannedCode? {
        val first = frames.firstOrNull()
        val changed = first != null && qr != null &&
            (first.version != qr.version || first.ecLevel != qr.ecLevel || first.mask != qr.mask)
        if (value != code || changed) {
            code = value
            attempts = 0
            frames.clear()
        }
        if (qr != null) {
            if (qr.anomalies == null || qr.anomalies == 0) return ScannedCode(value, "QR_CODE", qr)
            frames.add(qr)
        }
        attempts++
        if (attempts < MAX_ATTEMPTS && frames.size < FRAME_COUNT) return null
        return ScannedCode(value, "QR_CODE", QrAnalyzer.resolveFrames(frames, value))
    }

    private companion object {
        const val MAX_ATTEMPTS = 6
        const val FRAME_COUNT = 5
    }
}
