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

## 1.1 — Bilgisayarda kurulum gerektirmeyen tarayıcı modu (önerilen)

1. Yeni APK'yı yükleyin. Telefonda **PC tarayıcı • Kurulumsuz** bağlantı türünü ve istediğiniz yönü seçip Başlat'a basın. Telefon IP ve anahtar gösterir.
2. [Releases](https://github.com/muhammedyusufolgun/Cep-Hoparlor/releases) sayfasından **Cep-Hoparlor-PC.html** dosyasını PC'ye kaydedin. Dosyayı güncel Chrome veya Edge ile açın; EXE, uzantı, sürücü veya kurulum gerekmez.
3. Tarayıcıda telefonun ters ses yönünü, ekrandaki özel IPv4 adresini ve anahtarı girin. Yerel ağ izni sorulursa kendi telefonunuz için onaylayın.
4. PC sesini telefona iletirken paylaşım penceresinde ekran veya sekme seçin ve ses paylaşımını etkinleştirin. Görüntü işlenmez veya aktarılmaz; yalnızca ses kullanılır. Sistem/konferans sesinin paylaşılabilirliği tarayıcı, işletim sistemi ve kurum ilkelerine bağlıdır. Desteklenmiyorsa güvenlik ayarlarını zayıflatmayın.
5. Android'den PC'ye aktarım için telefonda sistem sesi yakalama izni gerekir. PC tarayıcısında ses al modunu seçin.
6. Tarayıcı modu doğrudan yerel WebSocket TCP 45679 kullanır. Önceki AES-256-GCM/HMAC protokolü aynı şekilde uygulanır, ses verisi şifrelidir. HTML'yi güvenilir GitHub Release üzerinden indirin, anahtarı paylaşmayın. Bluetooth tarayıcı aktarımı yoktur; eski Android-Android Wi-Fi/Bluetooth modları korunmuştur.

Bu sürümün derleme çıktıları APK, HTML ve SHA256SUMS.txt dosyalarıdır. Önceki Windows yardımcı uygulaması kaynak kodda geriye dönük alternatif olarak kalır; kurulumsuz mod için gerekli değildir. Tarayıcı desteği ve fiziksel cihaz ses aktarımı ayrıca denenmelidir.

## 1.2 — PC Bluetooth PAN ve Aç/Kapat anahtarı

- PC'nin sesini telefonda duymak için telefonda **Ses al • Hoparlör**, **PC Bluetooth PAN • Kurulumsuz** seçeneklerini seçin.
- Telefon ve PC'yi sistem Bluetooth ayarlarından eşleştirin. Telefonda Bluetooth internet paylaşımını açın. Windows 11 Bluetooth ve cihazlar > Cihazlar ekranından telefonun PAN ağına katılın (Access Point/Erişim noktası).
- Uygulama tanınabilir Bluetooth PAN ağ arayüzünün özel IPv4 adresini gösterir. Ses aktarımı anahtarını açın. PC'deki HTML'ye bu IP ve anahtarı girin, PC sesini telefondan çal seçeneğini seçip paylaşılacak ekran veya sekmede ses paylaşımını işaretleyin.
- Aç/Kapat yalnızca Cep Hoparlör ses aktarımını başlatır / durdurur. Android'in Bluetooth ve internet paylaşım ayarları sistem ayarlarından yönetilir. PAN modu yalnızca tanınan PAN arayüzüne bağlanır, Wi-Fi'ye sessizce geçmez. Cihaz PAN desteklemiyorsa ya da arayüz uygulamaya görünmüyorsa bu mod kullanılamaz.
- Bluetooth eşleştirmesi tek başına PC'de standart A2DP hoparlör oluşturmaz. Bluetooth PAN, IP üzerinden tarayıcı sesini taşır; PC uygulaması kurulmaz. Ham 48 kHz stereo ses yaklaşık 1.536 Mbit/s gerektirir; Bluetooth PAN'ın gerçek bant genişliği yetersizse kesinti olabilir. HD için Wi-Fi tercih edilir. Fiziksel PAN testi yapılmamıştır.

## 1.3 — Sade, yalnızca alıcı ana ekran

Android uygulaması artık yalnızca ses alır; mikrofon ve ekran/sistem sesi yakalama izinleri kaldırılmıştır. Ana ekranda hoparlör alanı, imza, oval köşeli **Ses aktarımı Kapalı/Açık** ve **Eşleştir** butonları bulunur. Ses sinyali alındığında çemberin içi açık mavi; sessizlikte açık gri olur. Açık aktarım düğmesi de açık mavidir.

Bağlantı türü, IP ve seçilebilir eşleştirme anahtarı yalnızca Eşleştir penceresinde gösterilir. PC tarafında resmi HTML dosyası yalnızca bilgisayar sesini telefona gönderir; uygulama kurulumu gerekmez. Önceki sürüm anahtarı yükseltmede bir kez güvenlik için yenilenir; bilgisayarda yeni anahtarı girin. Önceki Android gönderici özelliği bu sürümde yoktur. Fiziksel cihaz testleri ayrıca yapılmalıdır.

## 1.4 — Hatırlanan eşleşme ve kısa butonlar

Ana ekranda tek satır **Ses Kapalı / Ses Açık** ve turuncu **Eşleştir** düğmesi bulunur. İlk başarılı şifreli bağlantıdan sonra telefon seçilen bağlantı türünü ve mevcut anahtarını korur. PC HTML dosyası, tarayıcı destekliyorsa IP ve dışarı aktarılamayan HMAC CryptoKey nesnesini IndexedDB'ye kaydeder; sonraki kullanımda anahtar yeniden yazılmaz. Eşleşme butonu yalnızca ilk kurulum veya isteğe bağlı değişiklik içindir. Eski eşleşmeyi iptal etmek için ses kapalıyken Eşleştir > Eşleşmeyi değiştir; PC tarafında da Eşleşmeyi değiştir seçeneği kullanılır.

Ses açıkken bağlantı kesilirse telefon ve açık PC tarayıcı oturumu yeniden bağlanmayı dener. PAN arayüzü değişirse telefon dinleme soketini yeniden açar. IP değişmişse PC'de yeni IP girilmesi gerekebilir, kayıtlı anahtar kullanılabilir. Tarayıcı yeniden başlatılırsa ses paylaşımı izni tekrar gerekir; yerel dosya için kalıcı tarayıcı depolaması engelliyse eşleşme yalnızca açık oturumda hatırlanır.

## 1.5 — Bluetooth ve Wi-Fi

Yalnızca Bluetooth ve Wi-Fi seçenekleri vardır. Bluetooth, Windows ile Bluetooth PAN üzerinden çalışır; Android'in standart uygulama API'leri telefonun doğrudan A2DP hoparlörü olarak kullanılmasını sağlamaz. Windows'ta eşleştirmeye ek olarak telefonda Bluetooth internet paylaşımını açıp Windows'ta telefonun PAN ağına katılmak gerekir. Wi-Fi için aynı yerel ağ yeterlidir. Telefonda Eşleştir menüsünden modu seçin, PC bağlantısını kopyalayın veya yalnızca güvenilir PC ile paylaşın, Tamam'a ve Ses Kapalı düğmesine basın. Resmi HTML'yi Chrome/Edge'de açıp bağlantıyı tek alana yapıştırın. Sistem/sekme ses paylaşımı için tarayıcı izni gereklidir.

Telefon eşleştirme anahtarını ekranda göstermez. 1.5 yükseltmesinde eski anahtar yenilenir. PC bilgisi gizli anahtarı içerir; herkese açık paylaşmayın. Başarılı şifreli bağlantı sırasında Eşleştir düğmesi pasiftir; ses aktarımını kapatarak bağlantı türünü değiştirebilirsiniz. Açık tarayıcı oturumu kesinti sonrası otomatik yeniden bağlanır; telefon IP adresi değişirse yeni PC bağlantısını paylaşmak gerekir. Fiziksel Windows/Android testi yapılmamıştır. Bluetooth PAN arayüzüne erişim ve bant genişliği cihaza bağlıdır.

## 1.6 — Yalnızca Bluetooth

Wi-Fi modu ve bağlantı türü seçicisi kaldırıldı. Telefon yalnızca Bluetooth PAN arayüzünde dinler; Wi-Fi'ye geçiş yoktur. Eşleştir penceresi Bluetooth ayarları, Bluetooth paylaşımı ve güvenli PC bağlantısını içerir. Windows'ta telefonla eşleşin, telefonda Bluetooth internet paylaşımı açın, Windows'ta PAN ağına katılın. PC HTML dosyasını Chrome/Edge ile açın ve ilk bağlantı bilgisini girip ses paylaşımına izin verin. Önceki Bluetooth eşleşmesi korunur; daha önce Wi-Fi ile bağlandıysanız PC bağlantısını bir defa yeniden kopyalayın. Fiziksel test yapılmamıştır.
