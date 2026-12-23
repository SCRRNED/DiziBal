# DiziBal

**DiziBal**, `dizibal.org` sitesini Android telefon ve tabletlerde hızlı, sade ve reklamsız bir
deneyimle açan açık kaynak bir uygulamadır. Açılış reklamı, üyelik ekranı veya bekleme ekranı
yoktur; site doğrudan açılır.

Basit bir tarayıcı sarmalayıcısı değildir: reklam ve izleyici alan adlarını engeller, reklam
katmanını atlar, popup ve dış bağlantıları kontrol eder, sayfa oynatıcısını tam ekranda açar.
Yalnızca telefon ve tablet içindir. Android TV desteği yoktur.

## ⬇️ APK İndir

### [➡️ DiziBal 1.0.0 APK'yı indir (266 KB)](https://github.com/SCRRNED/DiziBal/releases/download/v1.0.0/DiziBal-1.0.0.apk)

Doğrudan indirme bağlantısı:

```
https://github.com/SCRRNED/DiziBal/releases/download/v1.0.0/DiziBal-1.0.0.apk
```

- [Tüm sürümler](https://github.com/SCRRNED/DiziBal/releases)
- [Zapstore mağaza sayfası](https://zapstore.dev/apps/com.dizibal.app)
- [Uygulama sayfası](https://scrrned.github.io/DiziBal/)

| | |
|---|---|
| Paket adı | `com.dizibal.app` |
| Sürüm | 1.0.0 (versionCode 1) |
| Boyut | 266 KB |
| Android | 7.0 ve üzeri (minSdk 24, targetSdk 35) |
| SHA-256 | `f51f635c969eb7d6ff73ac05d4968ba1271af69c0e4fd6c0a12e3b28096fa467` |

## Kurulum

1. Yukarıdaki APK bağlantısına dokunun ve dosyayı indirin.
2. İndirilen dosyayı açın; sorulursa "Bilinmeyen kaynaklara izin ver" seçeneğini açın.
3. **Kur**'a dokunun ve uygulamayı açın.

ADB ile kurulum:

```sh
adb install -r DiziBal-1.0.0.apk
```

## Özellikler

- Doğrudan DiziBal ana sayfası açılır; açılış reklamı, üyelik ekranı veya bekleme ekranı yoktur.
- Sayfa geçmişi, yenileme, ana sayfa, son sayfaya dönme, önbellek temizleme.
- İnternet kesildiğinde açıklayıcı hata ekranı ve "Tekrar Dene" düğmesi; bağlantı gelince otomatik yeniden deneme.
- WebView render süreci çökerse WebView otomatik yeniden oluşturulur ve sayfa yeniden yüklenir.
- Telefon/tablet: dokunmatik, pinch zoom, ekran döndürme, geri tuşu, klavye açıldığında düzenin korunması.
- Geri tuşu önce bir önceki sayfaya döner; WebView geçmişi boşsa uygulama kendi sayfa geçmişini kullanır.
- Reklam engelleme açma/kapama, filtre listelerini uygulama içinden güncelleme, engellenen istek sayısı.
- Sayfa oynatıcısı (HTML5 video) tam ekranda açılır; site reklam katmanı atlanır.

## Mimari

```
app/src/main/java/com/dizibal/app/
  DiziBalApp.kt            Application: ayarlar, AdBlocker, filtre deposu
  MainActivity.kt          WebView, menü, tam ekran, hata ekranı, köprü komutları
  adblock/
    AdBlocker.kt           İstek filtreleme motoru (Android bağımlılığı yok, JVM testli)
    FilterRepository.kt    Seed + EasyList/EasyPrivacy/Peter Lowe indirme ve önbellek
  web/
    DiziWebViewClient.kt   shouldInterceptRequest, shouldOverrideUrlLoading, hata/çökme
    DiziWebChromeClient.kt İlerleme, fullscreen, popup engelleme, izin reddi
  util/
    Prefs.kt               SharedPreferences
    UpdateChecker.kt       İsteğe bağlı güncelleme bildirimi (varsayılan kapalı)
app/src/main/assets/
  js/ads.js                Reklam gizleme, popup/yönlendirme kontrolü
  filters/seed.txt         118 alan adından oluşan gömülü başlangıç listesi
```

Sayfaya **JavaScript interface (`addJavascriptInterface`) eklenmez**. Sayfa ile uygulama
arasındaki iletişim, `shouldInterceptRequest` içinde yerel olarak yanıtlanan
`https://dzbridge.invalid/...` adresine gönderilen görsel istekleri (beacon) ile yapılır.

## Reklam engelleme motoru

### Ne engellenir
- Bilinen reklam, popunder, yönlendirme ve izleme alan adları (alt alan adları dahil, hızlı sonek araması ile; istek başına regex yok).
- DiziBal'ın kendi reklam uç noktaları: `/e/...` (reklam klibi ve tıklama yönlendirmesi) ve `/reklam/izlenim`.
- Reklam iframe'leri ve `.tbx` reklam katmanı CSS ile gizlenir; site scripti katmanı gizli görünce kendi "fail-open" davranışıyla içeriği açar.
- `window.open`, `target="_blank"` ve script kaynaklı dış bağlantı tıklamaları engellenir; dış bağlantılar için kullanıcıya onay sorulur. Yeni pencere istekleri WebView seviyesinde de reddedilir (`onCreateWindow` → false).

### Ne asla engellenmez
- `dizibal.org` ana dokümanları, CSS/JS, görseller, `/storage/...`.
- Video ve altyazı: HLS/M3U8, `.ts`, `.m4s`, `.mp4`, `.vtt`, `.srt`, `/video/...`.
- Site içi arama ve sayfalama istekleri.
- Main-frame doküman istekleri filtre motorunda engellenmez.

### Sınırlamalar (önemli)
WebView tabanlı engelleme uBlock Origin ile aynı güçte değildir:
- Service worker içinden yapılan istekler ve WebSocket trafiği tam filtrelenemez.
- Üçüncü taraf gömülü oynatıcıların (ör. YouTube/Vimeo iframe) kendi içindeki reklamlar engellenemez.
- Siteyle aynı alan adından sunulan ve reklam gibi görünmeyen içerikler ağ seviyesinde ayırt edilemez.
- Yalnızca alan adı seviyesindeki kurallar kullanılır; element gizleme kuralları (kozmetik) ve regex kuralları bilinçli olarak atlanır (sayfa/oynatıcı bozulmasın diye).
- İlk açılışta filtre listeleri indirilmez; "Filtre listelerini güncelle" seçilene kadar gömülü seed listesi kullanılır.

### Filtre listeleri ve lisansları
| Liste | Kaynak | Lisans |
|---|---|---|
| EasyList | https://easylist.to/easylist/easylist.txt | CC BY-SA 3.0 / GPLv3 (çift lisans) |
| EasyPrivacy | https://easylist.to/easylist/easyprivacy.txt | CC BY-SA 3.0 / GPLv3 (çift lisans) |
| Peter Lowe's Ad Server list | https://pgl.yoyo.org/adservers/ | CC BY-SA 4.0 |
| Gömülü seed (`seed.txt`) | Bu proje için elle derlendi | Proje lisansı |

Listeler uygulama özel dizininde (`files/filters/`) saklanır, başlangıçta bir kez ayrıştırılır, sayfa açılışında tekrar indirilmez. İndirme başarısız olursa eski kopya kullanılmaya devam eder.

## Kullanılan kütüphaneler ve lisansları
| Kütüphane | Sürüm | Lisans |
|---|---|---|
| AndroidX Core KTX | 1.15.0 | Apache 2.0 |
| Kotlinx Coroutines Android | 1.9.0 | Apache 2.0 |
| Kotlin stdlib | 2.0.21 | Apache 2.0 |
| JUnit (test) | 4.13.2 | EPL 1.0 |

Android Gradle Plugin 8.7.3 ve Gradle 8.9 yalnızca derleme zamanında kullanılır (Apache 2.0).

## Gizlilik ve güvenlik
- Yalnızca `INTERNET` ve `ACCESS_NETWORK_STATE` izinleri istenir. Kamera, mikrofon, konum, rehber, dosya izni yoktur.
- HTTPS zorunlu (`usesCleartextTraffic=false`, `MIXED_CONTENT_NEVER_ALLOW`); SSL hataları yok sayılmaz.
- `allowFileAccess=false`, `allowContentAccess=false`; dosya ve content URL erişimi kapalı.
- Web izin istekleri (`onPermissionRequest`) ve konum istekleri reddedilir.
- `WebView.setWebContentsDebuggingEnabled` yalnızca debug derlemede açıktır.
- `addJavascriptInterface` kullanılmaz.
- WebView güvenli gezinme (Safe Browsing) API 26+ cihazlarda açıktır.
- Dış bağlantılar otomatik açılmaz; yalnızca kullanıcı onayından sonra `http/https/mailto/tel/market` şemalarıyla sistem tarayıcısına yönlendirilir. `intent://` şeması reddedilir.
- Üçüncü taraf çerezler kapalıdır.

## Derleme

Gereksinimler: JDK 17+, Android SDK (platform 35, build-tools 35.0.0). Termux'ta native `aapt2` otomatik kullanılır.

```sh
./build.sh                 # debug APK  -> output/DiziBal-debug.apk
./build.sh assembleRelease # release APK -> output/DiziBal-release.apk
./build.sh test            # JVM unit testleri
```

`local.properties` içindeki `sdk.dir` kendi SDK yolunuza göre düzenlenmelidir.

### İmzalama
Bu projede kendi kendine üretilmiş bir release anahtarı vardır: `keystore/dizibal-release.jks`
(alias `dizibal`, parola `keystore/keystore.properties` içinde). `build.sh` bu dosyayı
otomatik okur. Gerçek dağıtım için kendi anahtarınızı üretip `keystore.properties`
dosyasını güncelleyin veya `DIZIBAL_KEYSTORE`, `DIZIBAL_STORE_PASSWORD`,
`DIZIBAL_KEY_ALIAS`, `DIZIBAL_KEY_PASSWORD` ortam değişkenlerini kullanın. Anahtarı
kaybederseniz yeni sürümleri mevcut kurulumun üzerine güncelleyemezsiniz.

### Güncelleme bildirimi
`app/build.gradle.kts` içindeki `UPDATE_URL` boşken güncelleme kontrolü kapalıdır.
Bir JSON adresi verirseniz (`{"versionCode":2,"versionName":"1.0.1","url":"https://..."}`)
uygulama açılışta sessizce kontrol eder ve yeni sürüm varsa "Aç / Kapat" penceresi gösterir.

## Test sonuçları

Bu ortamda (Termux, Android SDK, emülatör/ADB yok) çalıştırılabilen kontroller:

| Kontrol | Sonuç |
|---|---|
| `./build.sh` (debug derleme) | Başarılı — `output/DiziBal-debug.apk` |
| `./build.sh assembleRelease` (R8 + imzalı) | Başarılı — `output/DiziBal-release.apk` |
| `./build.sh test` — AdBlocker unit testleri | 10 test, 10 geçti, 0 hata |
| `apksigner verify` (release + debug) | Release: v2 imzası doğrulandı. Debug: doğrulandı |
| `aapt dump badging` | Paket `com.dizibal.app`, minSdk 24, targetSdk 35, izinler: INTERNET + ACCESS_NETWORK_STATE, yalnızca `LAUNCHER`; Leanback ve banner yok |
| `ads.js` sözdizimi (`node --check`) | Geçerli |
| Seed listesi doğrulama | 118 geçerli alan adı, hatalı satır yok |
| Filtre kaynak URL'leri | 3 kaynak da HTTP 200 |
| Canlı site analizi (HTML, player JS, CSP) | Reklam katmanı `/e/s`, `/e/g`, `/reklam/izlenim`, `llvpn.com/tag.min.js` ve GTM tespit edildi; CSP `form-action 'self'`; player `data-player-type="direct"` |

### Cihaz/emülatör testi yapılamayan senaryolar
Bu ortamda Android emülatörü ve bağlı cihaz bulunmadığı için aşağıdaki senaryolar
**çalıştırılmadı**. Kod derlenmiş ve statik olarak doğrulanmıştır; akışların gerçek cihazda
kontrol edilmesi gerekir:

- Telefon: açılış, ana sayfa, arama, dizi/film detayı, bölüm açma, video oynatma,
  reklam engelleme, geri tuşu, tam ekran video, ekran yönü değişimi, internet kesintisi,
  WebView çökme sonrası kurtarma.
- Filtre güncelleme akışı.

## Bilinen sınırlamalar
- Site şu anda dizi sayfasındaki video kaynağını `https://dizibal.org/video/bolum/<id>` üzerinden sunuyor; bu uç nokta test anında HTTP 502 döndü (site sunucusu kaynaklı). Uygulama bu hatayı engellemez; site düzeldiğinde web oynatıcı doğrudan çalışır.
- Site, video öncesi kendi reklam katmanını (tbx) ve "5 dakika izleme" kapısını kullanıyor. Uygulama reklam katmanını gizler (sitenin kendi fail-open kodu devreye girer), ancak sitenin erişim kapılarını veya güvenlik kontrollerini aşmaz ve `localStorage` verisini değiştirmez.
- Üçüncü taraf gömülü oynatıcı ve service worker reklamları tam engellenemez (bkz. Reklam engelleme sınırlamaları).
- Geliştirme makinesinde yalnızca `arm64`/Termux ortamı olduğundan release APK R8 ile küçültülmüştür; doğal kütüphane yoktur, tüm cihaz mimarilerinde çalışır.

## Geliştirme rehberi
- Site adresi: `app/build.gradle.kts` içindeki `HOME_URL`.
- Filtre kaynakları: `FilterRepository.sources`; seed listesi: `assets/filters/seed.txt`.
- Reklam gizleme seçicileri: `assets/js/ads.js` içindeki `ADS_CSS` ve `AD_SELECTOR`.
- Yeni bir sürüm için `versionCode` ve `versionName` değerlerini artırıp `./build.sh assembleRelease` çalıştırın ve `CHANGELOG.md` dosyasına sürüm notunu ekleyin.

## Lisans
MIT. Ayrıntılar için `LICENSE` dosyasına bakın.
