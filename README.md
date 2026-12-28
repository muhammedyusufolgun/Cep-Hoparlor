# Cep Hoparlör 1.7 — Bluetooth kontrol sürümü

**Muhammed Yusuf OLGUN**

Bu ön sürüm yalnızca Android Bluetooth eşleştirme durumunu gösterir. Bilgisayarda eşleştirme dışında yazılım çalıştırılmaması şartı nedeniyle PAN, Wi-Fi, HTML ve ağ ses alıcısı bu sürümde kaldırılmıştır. Android'in kamuya açık uygulama API'leri A2DP Sink profilini etkinleştirmeye izin vermediğinden bu APK bilgisayar sesi almaz. Ses Kapalı düğmesi durumu açıklar; sahte bağlantı veya ses göstergesi yoktur.

- Eşleştir metin bağlantısı Android Bluetooth ayarlarını açar.
- Bluetooth izni sadece eşleşme durumunu denetlemek içindir.
- 1.6 sürümü ve kaynakları önceki GitHub Release / tag'de korunur; 1.6, Bluetooth PAN ve PC HTML gerektirir.
- APK debug imzalıdır. Fiziksel cihaz testi yapılmamıştır.

Derleme: JDK 17, Android SDK 35, Gradle 8.11.1, `gradle :app:assembleDebug :app:lintDebug`.
