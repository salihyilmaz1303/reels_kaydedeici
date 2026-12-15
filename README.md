# Reels Kutusu

İki arkadaşın Instagram Reels, TikTok ve YouTube Shorts linklerini ortak kategorilere kaydettiği Android uygulaması.

- **Ortak alan:** Kategoriler ve kayıtlar ikiniz için de anında görünür. Herkes her kaydı düzenleyip silebilir.
- **Paylaş menüsü:** Instagram/TikTok/YouTube'da Paylaş → *Reels Kutusu'na kaydet*.
- **Kapak resmi ve başlık** link eklenirken otomatik alınır.
- **Gizli klasör:** Şifreyle kilitli, kayıtlar telefonda şifrelenip öyle saklanır; arkadaşın göremez. Kendi kategorileri vardır. Şifre unutulursa içerik kurtarılamaz.
- **Bildirim:** Arkadaşın bir şey eklediğinde bildirim gelir (uygulama yakın zamanda açıksa hemen, değilse en geç ~15 dakika içinde).
- **Yedek:** Menü → *Yedeği kaydet* ile JSON dosyası olarak Drive'a kaydedebilirsiniz.

## APK

Her `main` güncellemesinde GitHub Actions APK'yı derler ve `v1.0.<numara>` adlı bir Release olarak yayınlar. Uygulama açılışta bu son sürümü kontrol edip güncellemeyi önerir (bunun için deponun herkese açık olması gerekir).

## Kurulum (bir kerelik, Firebase)

1. https://console.firebase.google.com → **Proje ekle** (Analytics gerekmez).
2. **Build → Authentication → Başlayın → E-posta/Şifre**'yi etkinleştir.
3. **Build → Firestore Database → Veritabanı oluştur** (production mode, bölge: `eur3` veya yakın bir bölge).
4. Firestore → **Kurallar** sekmesine `firestore.rules` içeriğini yapıştır, iki e-postayı kendinizinkilerle değiştirip **Yayınla**.
5. **Proje ayarları → Uygulamalarınız → Android** ekle, paket adı `com.salih.reelskutusu`.
6. Aynı sayfadaki değerleri `firebase.properties` dosyasına yaz: `apiKey` (Web API Key), `appId` (Uygulama kimliği, `1:...:android:...`), `projectId`.
7. Commit → APK otomatik derlenir.

Not: `keystore/app.jks` APK imzalama anahtarıdır; güncellemelerin eskisinin üstüne kurulabilmesi için hep aynı anahtar kullanılır. Depo gizli (private) kalmalı.
