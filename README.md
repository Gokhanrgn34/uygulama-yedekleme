# Yedekle

Rehber, SMS, arama kayıtları, takvim, fotoğraf ve uygulama kurulum dosyalarını **kendi Google Drive'ınıza** yedekleyen Android uygulaması (Android 10+).

## Özellikler
- Günlük, istediğiniz saatlerde otomatik yedekleme (birden fazla saat)
- Rehber, SMS, arama kaydı, takvim ve fotoğraf geri yükleme; uygulama APK'larını yeniden kurma
- Grafikli özet ekranı, açık/koyu/dinamik tema

## Kurulum

### 1. İmza anahtarı (bir kez)
Google Drive bağlantısı, APK'nın hep aynı anahtarla imzalanmasını ister. Anahtarı **depoya koymayın** (depo herkese açık).

GitHub > Settings > Secrets and variables > Actions bölümüne iki secret ekleyin:
- `KEYSTORE_BASE64`: anahtar dosyasının base64 hali
- `KEYSTORE_PASSWORD`: anahtar parolası

Yeni anahtar üretmek isterseniz:

    keytool -genkeypair -keystore imza.jks -alias yedekleme -keyalg RSA -keysize 2048 -validity 10000
    base64 -w0 imza.jks

### 2. Google Cloud (bir kez)
1. https://console.cloud.google.com adresinde proje oluşturun.
2. **Google Drive API**'yi etkinleştirin.
3. OAuth onay ekranını doldurun (External) ve kendi Gmail adresinizi test kullanıcısı yapın.
4. İstemciler > Create client > **Android**: paket adı `com.gokhanrgn.yedekleme`, SHA-1 = anahtarınızın parmak izi (`keytool -list -v -keystore imza.jks -alias yedekleme`).

### 3. APK
[Releases](../../releases/latest) sayfasından indirin:
- `yedekle.apk`: telefondan doğrudan kurulur; **SMS yedekleme/geri yükleme yoktur**.
- `yedekle-tam-sms.apk`: SMS dahil. Play Protect telefondan kurulumu engelleyebilir; bilgisayardan USB hata ayıklama ile `adb install -r yedekle-tam-sms.apk` komutuyla kurun.

Secret'ları ekledikten sonra "Run workflow" ile yeniden derleyin.

## Android kısıtlamaları
- Android 13+ üzerinde elle kurulan uygulamada SMS/arama izinleri gri görünürse: Ayarlar > Uygulamalar > Yedekle > ⋮ > **Kısıtlanmış ayarlara izin ver**.
- SMS geri yüklerken uygulama geçici olarak varsayılan SMS uygulaması olur; bitince eskisini geri seçin.
- MMS ve uygulama içi veriler yedeklenmez. Fotoğraflar yedeklenir, videolar yedeklenmez.
- Yedekler Drive'da ayrıca şifrelenmeden (JSON) durur; Google hesabınızda iki adımlı doğrulama açık olsun.
- Google Play'de yayınlamak için SMS/arama kaydı izinleri özel onay gerektirir.
