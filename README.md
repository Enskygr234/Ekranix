# Ekranix

Android telefon ve Android TV için sade, hızlı bir IPTV oynatıcı.

## Özellikler

- **M3U / M3U8 / M3U Plus** listesini adresten ya da dosyadan yükleme
- **Xtream Codes** girişi: sunucu, kullanıcı adı, şifre (TS ya da HLS biçimi)
- `get.php?username=…&password=…` adresleri otomatik olarak Xtream API'ye çevrilir
- Gruplara göre filtreleme (`group-title`), kanal arama
- Kanal logoları (`tvg-logo`)
- Favoriler: kanala uzun bas
- HLS, DASH, MPEG-TS ve progressive yayınlar (Media3 / ExoPlayer)
- `#EXTVLCOPT:http-user-agent` ve `http-referrer` desteği
- Android TV: kumandayla gezinme, TV ana ekranında banner
- **Chromecast:** telefondan yayın ikonuna basıp kanalı TV'ye gönderme; TV'deyken kanal değiştirme
- Oynatırken kumandada **yukarı/aşağı** veya **CH+/CH-** ile kanal değiştirme
- Uzantısız adreslerde biçim tanınmazsa otomatik olarak HLS ile yeniden deneme

## APK'yı indirme

Her `main` push'unda GitHub Actions APK derler:

1. Repoda **Actions** sekmesini aç
2. En son **APK derle** çalışmasına gir
3. Aşağıdaki **ekranix-apk** dosyasını indir, zip'ten çıkan APK'yı cihaza kur

Android TV'ye kurmak için APK'yı USB bellek ya da "Send Files to TV" gibi bir uygulamayla aktarabilirsin.

## Geliştirme

Android Studio ile aç ya da komut satırından:

```bash
gradle assembleDebug
```

Gereksinimler: JDK 17, Android SDK 35, Gradle 8.9+.

## Proje yapısı

| Dosya | Görevi |
|---|---|
| `M3uParser.kt` | M3U listesini kanallara ayrıştırır |
| `PlaylistRepository.kt` | Listeyi indirir, önbelleğe alır, favorileri saklar |
| `MainActivity.kt` | Kanal listesi, gruplar, arama |
| `PlayerActivity.kt` | Tam ekran oynatıcı ve kanal değiştirme |

## Yol haritası

- [ ] EPG (XMLTV) ile yayın akışı
- [x] Xtream Codes girişi (sunucu / kullanıcı / şifre)
- [ ] Xtream filmler (VOD) ve diziler
- [ ] Birden fazla liste
- [ ] Telefonda kaydırarak kanal değiştirme
- [ ] Son izlenen kanalı hatırlama

> Ekranix yalnızca bir oynatıcıdır; içinde kanal ya da liste gelmez. Kullandığın listelerin yasal olduğundan emin ol.
