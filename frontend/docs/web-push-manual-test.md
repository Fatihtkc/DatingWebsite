# Web push: gerçek Firebase ve tarayıcıyla elle doğrulama

> **Bu rehber otomatik testlerin yerine geçmez, onları tamamlar.** Otomatik testler (2027-01-01 itibarıyla backend 264 unit/web ve 140 entegrasyon testi; frontend'de 7 dosyada 47 push testi; iki instance doğrulaması) Firebase'i ve tarayıcıyı **sahteyle** çalıştırır: gerçek FCM teslimatını, gerçek service worker'ı ve tarayıcı izin davranışını hiçbiri kanıtlamaz. Aşağıdaki adımlar yalnızca bunları kontrol eder; bir adımın geçmesi, ilgili otomatik testi gereksiz kılmaz.

**Güncellemeler:**
- **2026-11-27 (V12, çoklu cihaz):** üye başına birden çok cihaz (`push_devices`); çıkışta cihaz sunucudan hemen siliniyor (adım 3, 11, 16).
- **2026-12-24 (bağımlılıklar):** frontend `firebase` 13.5.1 (Messaging'in çalışan kodu 13.4.0'dakiyle aynı; yalnızca sürüm metni değişti). Backend'in FCM'e bağlandığı istemci (`ApacheHttp2Transport`, httpclient5) 5.6.6'ya çıktı: Spring Boot'un dayattığı 5.5.2 başka bir alan adının sertifikasını kabul ediyordu. Bu adımlar o değişiklikten sonra da hiç çalıştırılmadı; ilk gerçek deneme ikisini birlikte doğrular.
- **2026-11-28 (V13, cihaz sahipliği kanıtı):** bir token bir hesaba ancak tarayıcı, sunucunun o token'a **push ile gönderdiği tek kullanımlık kodu** geri gösterirse bağlanıyor (adım 3, 4 ve yeni 17–18). Ortamı bu sürümle başlatın: `powershell -ExecutionPolicy Bypass -File e2e/stack/stack.ps1 up -Build -Push`.

## Otomatik gerçek-Firebase kontrolü (2027-01-02: geçti)

`npm run e2e:up:push` ve ardından `npm run e2e:push` kurulu Chrome'u **geçici bir profille** açar ve gerçek FCM ile dört şeyi doğrular: kayıt (428 → 202 → 200, kod bu tarayıcıya ulaşır), SoulM kapalıyken sistem bildirimi, SoulM öndeyken yalnızca uygulama içi kutu, kapatınca cihazın silinmesi ve bildirimlerin kesilmesi. Aşağıdaki listeden 1, 2, 4 (Chrome'un genel bildirimi dışında) ve 6'nın ilk yarısı böylece doğrulandı. Kalanlar (bildirime tıklama, gizli sekme, çoklu cihaz, hesap değişimi, Windows bildirim penceresi, Firefox) hâlâ elle bakılmalıdır.

## Henüz gerçek ortamda doğrulanmamış davranışlar (2027-01-01 itibarıyla hâlâ geçerli)

Hepsi yalnızca sahte Firebase ile test edildi:

1. FCM token'ının gerçekten üretilmesi ve `push_devices`'e yazılması (adım 2–3).
2. **V13 kod push'unun gerçekten bu tarayıcıya ulaşması**, service worker'ın kodu açık sekmeye vermesi ve kaydın tamamlanması (adım 3). Data-only mesajların web'de `push` olayına `{data:{type,code}}` olarak geldiği varsayılıyor.
3. Sekme görünür değilken kod push'unda tarayıcının bildirim zorunluluğu ("Confirming notifications on this device." bildirimi) (adım 18).
4. Ön planda sistem bildirimi gösterilmemesi; Chrome'un "updated in the background" genel bildirimini göstermemesi (adım 6).
5. Bildirime tıklama yönlendirmesi (adım 9–10).
6. Çıkışta `DELETE /fcm-token` + `deleteToken` sonrası bildirimin gerçekten kesilmesi; oturum kendiliğinden bitince FCM'in token'ı UNREGISTERED bildirmesi (adım 11–12).
7. Birden çok cihazın aynı anda bildirim alması (adım 16).
8. Paylaşılan bir tarayıcının kanıtla bir hesaptan diğerine geçmesi, gerçek FCM ile (adım 17).

Bu liste, birim testlerinin (sahte Firebase, jsdom) **doğrulayamadığı** davranışları gerçek FCM ve gerçek tarayıcıyla kontrol etmek içindir. Durum (2027-01-01): **elle adımların hiçbiri çalıştırılmadı** (otomatik kontrol yukarıda). Bu adımlar bir insan gerektirir (izin penceresi, sistem bildirimleri); Playwright'ın Chromium'u gerçek FCM push alamaz, bu yüzden otomatikleştirilmedi. Her adımın sonucunu "Gözlenen" sütununa siz yazın.

## Güvenlik kuralları (test boyunca)

- FCM token'ını, VAPID anahtarını, `.env` değerlerini ve servis hesabı dosyasını **kopyalamayın, ekran görüntüsüne almayın, bir yere yapıştırmayın.**
- DevTools > Network'te `PUT /api/notifications/fcm-token` isteğinin yalnızca **durum kodunu** okuyun; *Payload* sekmesini açmayın.
- Veritabanında token'ın kendisini değil, yalnızca var olup olmadığını ve uzunluğunu sorgulayın (aşağıdaki komut böyle).
- Frontend ve backend kodu token'ı loglamaz. Backend, geçersiz token için yalnızca kullanıcı id'sini loglar.

## Ortam

Geliştirici veritabanı (`soulm_schema`, 3306) **kullanılmaz**: test hesapları, beğeniler ve cihaz kayıtları oluşturup siler; geliştirici verisi bundan etkilenmemelidir. (O veritabanı V15'e kadar güncel; gerekçe artık bekleyen migration'lar değil, verinin korunmasıdır.) Bunun yerine her `up` ile sıfırlanan izole E2E ortamı Firebase açık olarak başlatılır.

### Ön koşullar (Firebase konsolu, bir kez)

Değerleri bu dosyaya, bir sohbete ya da ekran görüntüsüne koymayın; yalnızca aşağıdaki yerlerde durur.

- Aynı Firebase projesinde: **Cloud Messaging API (V1)** etkin olmalı (Project settings > Cloud Messaging). Web uygulaması kayıtlı olmalı; yapılandırmasındaki altı değer `VITE_FIREBASE_API_KEY`, `_AUTH_DOMAIN`, `_PROJECT_ID`, `_STORAGE_BUCKET`, `_MESSAGING_SENDER_ID`, `_APP_ID` olur.
- **Web push sertifikası** (Cloud Messaging > Web configuration > Generate key pair): açık anahtar `VITE_FIREBASE_VAPID_KEY` olur. Özel anahtarı hiçbir yere kopyalamayın.
- **Servis hesabı anahtarı** aynı projeden (Project settings > Service accounts > Generate new private key). Dosya yalnızca `backend/src/main/resources/firebase-service-account.json` olarak durur (gitignore'da, JAR'a girmez). `-Push`, backend'e bu dosyayı `--app.firebase.credentials=file:…` ile verir. Varsayılan "Firebase Admin SDK" hesabının FCM göndermeye yetkisi vardır; özel bir hesap kullanılıyorsa FCM gönderme izni olmalıdır.
- Yedi `VITE_FIREBASE_*` değeri `frontend/.env` ya da `frontend/.env.local` içinde (ikisi de gitignore'da; şablon `frontend/.env.example`). Bunlar tarayıcıya giden açık değerlerdir ama yine de paylaşmayın. Dolu olduklarını değer göstermeden şöyle kontrol edin: `grep -cE '^VITE_FIREBASE_[A-Z_]+=.+' frontend/.env` → `7`.
- İşletim sistemi bildirimleri tarayıcı için açık olmalı (Windows: Ayarlar > Sistem > Bildirimler; "Rahatsız etmeyin" / odak modu kapalı). Aksi hâlde push gelse de sistem bildirimi görünmez.
- Tarayıcı bildirim izni yalnızca bir kullanıcı tıklamasıyla istenir ve `localhost` dışında HTTPS gerekir; bu rehber yalnızca `http://localhost:3000` ile çalışır.

1. Docker Desktop çalışıyor olsun. `frontend/.env` dosyasında yedi `VITE_FIREBASE_*` değeri dolu olsun (backend servis hesabıyla aynı Firebase projesi). `backend/src/main/resources/firebase-service-account.json` mevcut olsun.
2. `frontend/` içinde: `npm run e2e:up:push` (gerekirse önce `-Build` için: `powershell -ExecutionPolicy Bypass -File e2e/stack/stack.ps1 up -Build -Push`).
   - Beklenen: çıktıda `Firebase push is ON for this run.` görünür ve backend ayağa kalkar. `e2e/.run/backend.log` içinde Firebase başlatma hatası yoktur.
3. Ayrı bir terminalde `npm run dev`. Uygulamayı **`http://localhost:3000`** adresinde açın (`127.0.0.1` değil; `localhost` güvenli bağlam sayılır, push için HTTPS gerekmez).
4. Tarayıcılar:
   - **A (alıcı):** Chrome veya Edge'in normal bir profili. Gizli pencere olmaz: gizli modda push çalışmaz. Brave'de "Use Google services for push messaging" açık olmalıdır. Firefox da desteklenir.
   - **B (gönderen):** başka bir tarayıcı ya da gizli pencere. B'de push açılmaz.
5. Hesaplar (`e2e/support/accounts.ts`): A'da **Ayla**, B'de **Deniz**. Ortam her `up` ile sıfırlanır; beğeni ve eşleşme yoktur.

Veritabanı kontrolü (token değeri yazdırılmaz; parola konteynerin kendi ortamından alınır):

```powershell
docker exec soulm-e2e-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot soulm_e2e -e "SELECT u.first_name, COUNT(d.id) AS devices, MAX(CHAR_LENGTH(d.token)) AS longest_token FROM users u LEFT JOIN push_devices d ON d.user_id = u.id GROUP BY u.id, u.first_name"'
```

## Testler

| # | Adımlar | Beklenen sonuç | Gözlenen |
|---|---|---|---|
| 1 | **Yapılandırma.** A'da Ayla olarak giriş yapın. Sayfa açılışında izin penceresi çıkmadığına bakın. Settings'e gidin. | İzin penceresi **çıkmaz**. Settings > Notifications altında "Notifications on this device" kartı ve "Turn on notifications" düğmesi görünür. Kart yoksa bir `VITE_FIREBASE_*` değeri eksiktir (dev sunucusunu `.env` değişikliğinden sonra yeniden başlatın). Console'da Firebase hatası yoktur. | |
| 2 | **İzin ve service worker.** "Turn on notifications" > tarayıcı penceresinde **Allow**. DevTools > Application > Service workers. | `firebase-messaging-sw.js` kayıtlı ve *activated*. Scope `http://localhost:3000/firebase-cloud-messaging-push-scope`. Hiçbir sayfayı kontrol etmez (Clients listesinde SoulM sayfası yoktur). Push aboneliği vardır. | |
| 3 | **Token kaydı ve cihaz kanıtı (V13).** Aynı tıklamada Network'te `fcm-token` isteklerine bakın (yalnızca durum kodları; gövdeleri açmayın). Sonra veritabanı komutunu çalıştırın. | Sırasıyla: `PUT /api/notifications/fcm-token` → **428** (yeni token, kanıt yok), `POST /api/notifications/fcm-token/challenge` → **202**, birkaç saniye içinde ikinci `PUT` → **200**. Sekme görünür olduğu için ekstra bildirim **çıkmaz**. Bundan sonra sayfa yenilendiğinde tek `PUT` → **200** yeterlidir (token zaten bu hesabın). Kart "On" ve "Turn off on this device" gösterir. Ayla için `devices = 1`, `longest_token` 1024'ün altında (V12 sınırı; eski sütun 255'ti). Application > Local storage'da `soulm.push.owner` = Ayla'nın id'si. | |
| 4 | **Kayıt hatası.** "Turn off on this device". DevTools > Network'te `fcm-token/challenge` URL'sini engelleyin (*Block request URL*). "Turn on notifications". Sonra engeli kaldırıp tekrar deneyin. | Engelliyken kart **kırmızı uyarı** gösterir ("We couldn't reach SoulM…") ve "On" olmaz; `soulm.push.owner` yazılmaz. Engel kalkınca 200 ve "On". Uygulamanın geri kalanı etkilenmez. | |
| 5 | **Arka plan.** A'da SoulM sekmesini açık bırakıp başka bir sekmeye geçin (ya da pencereyi küçültün). B'de Deniz, Discover'dan Ayla'yı beğensin. | A'da sistem bildirimi: **"New Like! 💕" / "Someone likes you!"**, SoulM simgesiyle. | |
| 6 | **Ön plan.** A'da SoulM sekmesi önde ve odakta olsun (ör. Discover). B'de Deniz, Likes sayfasından Ayla'ya verdiği beğeniyi geri alsın ve Discover'dan tekrar beğensin. | A'da sistem bildirimi **çıkmaz**. Sağ altta bildirim kutusu (başlık ve metin, "View" ve kapat düğmesi) görünür, 8 sn sonra kaybolur. Zil sayacı hemen güncellenir. Chrome "This site has been updated in the background" genel bildirimi gösterirse bunu **bulgu olarak** not edin. | |
| 7 | **Eşleşme.** A'da Ayla, B'deki Deniz'i beğensin (Deniz önce Ayla'yı beğenmişti). İki tarafı da gözleyin. | Ayla'ya (A, sekme durumuna göre 5 ya da 6 gibi) **"New Match! 🎉"**. Deniz'de push açık değil, bildirim yalnızca uygulama içinde görünür. | |
| 8 | **Mesaj.** A'da **tüm SoulM sekmelerini kapatın** (açık sekme sohbet bağlantısı tutar; backend mesaj push'unu yalnızca bağlantı yokken gönderir). B'de Deniz, Ayla'ya mesaj yazsın. | A'da mesaj için sistem bildirimi çıkar. SoulM sekmesi açıkken mesaj push'u **gelmez**: bu backend kuralıdır, hata değildir. | |
| 9 | **Tıklama, sekme açıkken.** A'da SoulM sekmesi başka bir sayfadayken (ör. Likes) ve odakta değilken bir bildirim tetikleyin, sonra bildirime tıklayın. | O sekme öne gelir ve **/app/notifications** sayfasına geçer. Yeni sekme açılmaz. | |
| 10 | **Tıklama, sekme kapalıyken.** A'daki tüm SoulM sekmeleri kapalıyken (adım 8'deki gibi) gelen bildirime tıklayın. | Yeni sekmede **/app/notifications** açılır; oturum kendiliğinden geri yüklenir (giriş istenmez). | |
| 11 | **Çıkış.** A'da Ayla "Log out". Application'a bakın. Sonra B'de Deniz yeni bir bildirim tetiklesin (beğeniyi geri alıp tekrar beğenme). Veritabanı komutunu bu tetiklemeden önce ve sonra çalıştırın. | `soulm.push.owner` silinir; push aboneliği kalkar (service worker kayıtlı kalabilir, sorun değil). A'da **bildirim çıkmaz.** Network'te çıkıştan hemen önce `DELETE /api/notifications/fcm-token` → **204** görünür (yalnızca durum kodu) ve veritabanında Ayla için `devices = 0` olur (tetiklemeden önce). Oturum kendiliğinden biterse (adım 12) sunucu çağrılamaz; o zaman token yalnızca tarayıcıda silinir, sonraki gönderimde `e2e/.run/backend.log` içinde `Removed invalid FCM token for user <id>` görünür. | |
| 12 | **Oturumun kendiliğinden bitmesi.** Ayla'yla tekrar girip push'u açın (adım 2–3). B'nin yanında üçüncü bir pencerede (ör. başka bir tarayıcı) **Ayla** olarak giriş yapıp Settings'ten şifresini değiştirin. A'da herhangi bir sayfaya geçin. | A'daki oturum biter (giriş sayfası veya "oturum süresi doldu" uyarısı). `soulm.push.owner` silinir, push aboneliği kalkar. Sonraki bir tetiklemede A'da bildirim çıkmaz. | |
| 13 | **Hesap değişimi.** A'da Ayla push açıkken çıkış yapın, aynı tarayıcıda **Kerem** olarak girin, Settings'e bakın. Sonra Ayla için bildirim tetikleyin. | Kerem'de kart "Turn on notifications" (Off) gösterir; Ayla'nın bildirimleri A'da **görünmez**. Kerem açarsa adım 3 Kerem için geçerlidir. | |
| 14 | **Personel hesabı.** A'da çıkış yapıp moderatörle girin. | Staff ekranında push kartı yoktur ve hiçbir üye bildirimi görünmez. | |
| 15 | **İzin engellendi.** A'da adres çubuğundaki site ayarlarından bildirimleri **Block** yapın, Settings'i yenileyin. Sonra ayarı geri alın. | Kart "Notifications are blocked for this site…" açıklamasını gösterir, düğme göstermez. Ayar sıfırlanınca kart yeniden "Turn on notifications" gösterir. | |
| 16 | **Birden çok cihaz (V12).** Ayla'yla iki ayrı tarayıcı profilinde push açın: P1 ve P2. Bildirim tetikleyin. Sonra P1'de çıkış yapıp tekrar tetikleyin. | İlk tetiklemede **ikisi de** bildirim alır, veritabanında `devices = 2`. P1 çıkış yapınca yalnızca **P2** alır, `devices = 1`. | |

Ek adımlar (V13):

| # | Adımlar | Beklenen sonuç | Gözlenen |
|---|---|---|---|
| 17 | **Paylaşılan tarayıcı, kanıtla (V13).** A'da Ayla push açıkken **çıkış yapmadan** pencereyi kapatıp yeniden açın; DevTools > Application > Local storage'dan yalnızca `soulm.refreshToken` girdisini silin (oturum bitmiş gibi). Sonra A'da **Deniz** olarak girip push'u açın. Veritabanı komutunu çalıştırın. | Deniz'in açması sırasında `PUT` → **428**, `challenge` → **202**, ikinci `PUT` → **200** görünür: token Deniz'e ancak bu tarayıcı kodu aldığı için bağlanır. Deniz `devices = 1`. Oturum bitince tarayıcı eski token'ı sildiği için Deniz'in token'ı yenidir; Ayla'nın eski satırı (`devices = 1`) Ayla'ya bir sonraki gönderimde FCM UNREGISTERED dönünce silinir (`backend.log`: `Removed invalid FCM token`). A'da Ayla'ya ait bildirim **görünmemeli**. (Token'ı bilen ama tarayıcısı olmayan birinin bunu yapamaması otomatik olarak `PushDevicesIT.knowingAnotherMembersTokenIsNotEnoughToTakeTheDeviceOver` ile test edildi; token'ı elle kopyalayarak denemeyin.) | |
| 18 | **Görünmeyen sekmede kod push'u.** Ayla'yla push kapalıyken Settings'i açın, "Turn on notifications"a tıklayın ve **hemen** pencereyi küçültün. | Sistem bildirimi "SoulM — Confirming notifications on this device." görünür (kod görünmez); pencereyi açınca kart "On" olur. Kart "On" olmazsa (kod beklerken süre dolduysa) bunu not edin. | |

## Bitirme

`npm run e2e:down` (backend durur, konteynerler silinir). Push aboneliği tarayıcıda kalırsa: Application > Service workers > *Unregister* ve site ayarlarından bildirim iznini sıfırlayın.

## Notlar

- Token'lar V12'den beri `push_devices.token` (1024 karakter) alanında; eski `notification_settings.fcm_token` (255) yalnızca geriye uyumluluk için okunuyor. 1024'ten uzun bir token 400 `VALIDATION_FAILED` alır.
- Unit testler: `src/features/push/*.test.ts(x)`, `src/config/firebaseConfig.test.ts`.
