# Cep Hoparlör

**Muhammed Yusuf OLGUN** — Android ve Windows arasında sunucusuz, yerel ağda canlı ses aktarımı. 48 kHz, 16 bit stereo PCM (1,536 Mbit/sn ham ses), AES-256-GCM ile şifreli akış.

## Kurulum ve kullanım

1. GitHub Releases sayfasındaki APK'yı Android 10+ telefonunuza kurun. APK geliştirme (debug) imzasıyla üretilir; kurumsal/üretim imzası değildir.
2. Windows 10/11 x64 için Windows ZIP'i klasöre çıkartın ve `Cep-Hoparlor-Windows.exe` dosyasını açın.
3. Alıcıda **Ses al** seçin. Wi-Fi için iki cihaz aynı yerel ağda olmalıdır. Alıcı IP'sini ve eşleştirme anahtarını güvenli şekilde göndericiye aktarın. Windows güvenlik duvarında yalnızca güvenilen özel ağ için TCP 45678'e izin verin; portu internete açmayın.
4. Göndericide **Ses gönder** seçin, alıcı IP'sini ve anahtarı girip başlatın. Android'de sistem sesini yakalama iznini onaylayın. Windows varsayılan ses çıkışını stereo seçin. Yönü ters çevirmek için her iki tarafta durdurup rollerini değiştirin.
5. Bluetooth için iki Android'i sistem Bluetooth ayarlarından eşleştirin; uygulamada Bluetooth'u seçin, alıcıyı başlatın ve göndericide eşleşmiş cihazı seçin. RFCOMM üzerinden aynı güvenli protokol kullanılır. Cihazın Bluetooth bant genişliği yetersizse Wi-Fi tercih edin.
6. Canlı ses sinyali geldiğinde hoparlör alanı açık mavi olur. Bağlantı koptuğunda aktif oturum otomatik tekrar bağlanır; Android yakalama izni iptal edilirse yeniden izin verilmelidir. Android bildiriminden veya ana ekrandan durdurabilirsiniz.

## Destek ve sınırlar

- Android 10+ sistem ses yakalama: yalnızca Android'in izin verdiği medya, oyun ve bilinmeyen kullanım türleri. Telefon araması, DRM içerikleri ve çoğu Android konferans sesleri yakalanamaz; engeller aşılmaz. Android kaynak cihazda yerel oynatma otomatik susturulmaz.
- Windows WASAPI loopback: varsayılan çıkış aygıtının sistem sesini aktarır; Teams/Zoom/Meet sesleri varsayılan çıkışta ise alınabilir. Mikrofon olarak görünmez, sanal ses sürücüsü içermez. Android alıcı seçili sistem ses çıkışına çalar; Bluetooth kulaklık/hoparlöre işletim sistemi yönlendirebilir. Windows doğrudan RFCOMM desteklemez; bilgisayar için Wi-Fi kullanın. Bluetooth PAN üzerinden IP erişimi varsa aynı Wi-Fi/IP modu kullanılabilir.
- Aktarım tek yönlüdür; rol değiştirilebilir, eşzamanlı çift yönlü görüşme değildir. Gecikme cihaza ve bağlantıya bağlıdır; ölçülmüş bir garanti yoktur. Android 17 cihazda fiziksel test yapılmamıştır.
- Eşleştirme rastgele 256-bit anahtarla yapılır; her oturum yeni rastgele meydan okumalar, HMAC-SHA256 karşılıklı doğrulama ve yeni AES-GCM oturum anahtarı kullanır. Sabit boyutlu 20 ms çerçeveler, artan nonce, doğrulanmamış çerçeveyi çalmama; anahtarları sadece güvenilen cihazlara aktarın. Kayıtlı anahtarlar Android özel uygulama alanında ve Windows kullanıcı profilinde saklanır; Windows dosyası ayrıca DPAPI ile şifrelenmez. Anahtarı yenilemek eski cihaz yetkisini kaldırır. Protokol bağımsız güvenlik denetiminden geçmemiştir.
- Üçüncü taraf ses aktarım sunucusu yok; tek alıcı ve tek gönderici. Arka planda Android foreground service görünür bildirimle çalışır; zorla durdurma/yeniden başlatma sonrası otomatik yakalama başlatılmaz.

## Derleme

Android: JDK 17, Android SDK 35, Gradle 8.11.1: `gradle :app:assembleDebug :app:lintDebug`.
Windows: .NET 8: `dotnet publish windows/CepHoparlor.csproj -c Release -r win-x64 --self-contained true`.
GitHub Actions APK imzasını kontrol eder, SHA-256 dosyası üretir, Windows ZIP ile beraber Releases sayfasına yükler. Fiziksel ses testi ayrıca yapılmalıdır.
