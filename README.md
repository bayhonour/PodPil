# PodPil — Android için AirPods pil göstergesi

AirPods'un yaydığı Bluetooth LE sinyallerini (Apple "Proximity Pairing" paketi) okuyup
sol / sağ kulaklık ve kutunun pil seviyesini canlı gösterir. İnternet izni yoktur, veri cihazdan çıkmaz.

## Özellikler
- Sol, sağ ve kutu için animasyonlu pil halkaları, şarj ve "kulakta" göstergesi
- Model tanıma: AirPods 1-4, Pro 1-3, Max, Beats serisi
- Yakında birden çok kulaklık varsa en güçlü sinyali seçer
- İsteğe bağlı kalıcı bildirim (arka planda düşük güçle tarar, açılışta otomatik başlar)
- Android 12+ için yalnızca "Yakındaki cihazlar" izni; konum istemez

## Derleme
**Android Studio:** klasörü *Open* ile aç → Gradle senkronize olsun → ▶ Run.
APK almak için: *Build → Build App Bundle(s) / APK(s) → Build APK(s)*.

**GitHub ile (Android Studio olmadan):** projeyi bir GitHub deposuna yükle.
*Actions* sekmesinde "APK derle" çalışır; bitince *Artifacts* altından `PodPil-apk` indir.

Gereksinim: Android 8.0+ ve BLE destekli telefon.

## Notlar
- Apple pil seviyesini %10'luk adımlarla yayınlar.
- Kutu pili yalnızca kapak açıkken görünür.
