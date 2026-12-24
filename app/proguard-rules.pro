# Имена форматов, режимов и уровней коррекции входят в JSON сохранённых карт.
-keep enum com.google.zxing.BarcodeFormat { *; }
-keep enum com.google.zxing.qrcode.decoder.ErrorCorrectionLevel { *; }
-keep enum com.google.zxing.qrcode.decoder.Mode { *; }

# ML Kit создаёт регистраторы из метаданных манифеста через пустой конструктор.
-keep class com.google.mlkit.** implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}
# CameraX находит реализацию Camera2 по имени класса из ресурсов.
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { public <init>(); }
