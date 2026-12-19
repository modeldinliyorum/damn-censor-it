# Damn, CENSOR IT!

Android 10+ için çevrimdışı fotoğraf düzenleyici ve canlı ekran maskesi. Türkçe arayüz, reklam veya hesap gerektirmez. Deneysel sürüm.

## Kurulum

[GitHub Actions](https://github.com/modeldinliyorum/damn-censor-it/actions/workflows/android.yml) sayfasında en son başarılı çalışmayı aç. GitHub hesabınla giriş yaparak **Damn-Censor-It-debug** arşivini indir. ZIP içinden **Damn-Censor-It.apk** dosyasını çıkarıp kur. APK test anahtarıyla imzalanır. Farklı çalışmalarda anahtar değişebilir. İmza çakışırsa eski test sürümünü kaldırmak uygulama tercihlerini sıfırlar.

## Kullanım

- **Fotoğraf** sekmesinde seçilen bölgeler otomatik aranır. Seçim yoksa elle çizimle başlarsın. Bir bölgenin sağındaki stile dokunarak BETA, LOSER, SHHH veya bulanıklık seç. Maske ekle, taşı, köşelerinden boyutlandır veya sil. **Kopya kaydet** görüntüyü düzleştirip Pictures/CENSOR IT klasörüne PNG olarak kaydeder. Büyük görseller bellek sınırına göre küçültülebilir.
- **Canlı** sekmesinde en az bir bölge seç. Erişilebilirlik açıklamasını oku ve hizmeti etkinleştir. Her oturumda Android ekran paylaşımı onayı ister. Bildirimden veya uygulamadan duraklatabilir ve durdurabilirsin. Ayarları değiştirdiğinde duraklatıp devam et. Ekran kapandığında oturum sonlanır.
- **Ayarlar** sekmesinde stil, bulanıklık, kenar payı ve tespit eşiğini düzenle.

| Seçenek | Yeni görüntü geldiğinde |
| --- | --- |
| A · Akıcı (varsayılan) | Analiz sonrası seçilen alanlara maske çizilir. |
| B · Korumacı | Ekran değişimi algılanınca analiz sırasında geçici bulanıklık uygulanır. |
| C · Hibrit | Kaydırma veya büyük sahne değişimi algılanınca geçici bulanıklık uygulanır. |

## Sınırlar ve gizlilik

Görüntü analizi telefonda yapılır. Uygulama internet izni istemez. Erişilebilirlik hizmeti maske çizer ve kaydırma/pencere olaylarını dinler. Erişilebilirlik ağacını okumaz veya dokunma eylemi gerçekleştirmez. Canlı modda ekran kaydı diske yazılmaz. Duraklatma ekran paylaşımı oturumunu açık bırakır. Tamamen kapatmak için **Durdur** seç.

Canlı maske sadece ekrandaki bir katmandır. Başka uygulamaların kaydettiği dosyaların sansürleneceğini varsayma. İlk kareler görünebilir. Güvenli pencereler ve DRM içeriği desteklenmez. Hareket, kısmi görüş ve ekranın maskeyi tekrar yakalaması geçici kayıplara yol açabilir. Özel fotoğraflarda dışa aktarmadan önce sonucu incele. Bulanıklık ayrıntıları tamamen gizlemeyebilir.

11 seçim yüz, baş, gövde, kollar, bacaklar, ayaklar, kadın bel, kadın göğüs, erkek göğüs, kalça ve üst bacaklardır. **Model cinsiyet belirlemez.** Bel ve göğüs alanları görünen tüm kişilerde anatomik konuma göre yaklaşık hesaplanır. İki göğüs seçeneği açıksa birinci stil uygulanır. Baş yüzü, bacaklar üst bacakları kapsar. Poz sayısı fotoğrafta 8, canlıda 4 ile sınırlıdır.

## Geliştirme

Derleme, birim testleri, lint ve cihaz testleri [GitHub Actions yapılandırmasında](.github/workflows/android.yml) tanımlıdır. JDK 17, Gradle 8.11.1, Android SDK 35. Modeller derleme sırasında indirilip [SHA-256](models.sha256) ile kontrol edilir. Uygulama içinden model indirmesi yapılmaz.

Fiziksel cihaz hedefi Redmi Note 12 Pro Speed Edition, Snapdragon 778G, Android 12, MIUI 14. Emülatör testleri gerçek telefondaki gecikmeyi doğrulamaz. Fotoğrafı yatay/dikey düzenleme, hızlı kaydırma, çoklu kişi, bildirim denetimleri, döndürme ve kilitlemeyi ayrı ayrı sınayın. Her modda ilk görünümden maskeye geçen süreyi, kaçırılan bölgeleri, aşırı kaplamayı ve 15 dakika sonraki sıcaklığı kaydedin.

## Lisanslar ve kaynaklar

Uygulama kaynak kodu [GPL-3.0-only](LICENSE). Görseller proje sahibi tarafından sağlandı. Üçüncü taraf bileşen ve model lisansları kendi koşullarına tabidir.

- [MediaPipe](https://github.com/google-ai-edge/mediapipe) Tasks Vision 0.10.29, [Apache 2.0](https://github.com/google-ai-edge/mediapipe/blob/master/LICENSE).
- [BlazeFace short range](https://ai.google.dev/edge/mediapipe/solutions/vision/face_detector) ve [Pose Landmarker Lite](https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker) modelleri Google MediaPipe model deposundan alınır.
