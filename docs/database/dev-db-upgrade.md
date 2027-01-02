# Geliştirici veritabanını V3–V22'ye yükseltme (runbook)

**Durum (2026-11-28):** `soulm_schema` V1'de baseline alındı ve V2'yi uyguladı. **V3–V22 uygulanmadı.** V18 `users` tablosundaki dört kullanılmayan sütunu (`age_preference`, `distance_preference`, `personality_score`, `confirmed`) içeriğiyle birlikte siler; V16 personel oturumlarını kapatır ve personel ilk girişte iki adımlı doğrulama kurar. Ötekiler ekleme yapar (V14, 2026-12-21: fotoğraf inceleme kaydı ve sohbet fotoğrafı şikâyetleri; yalnızca ekleme yapar, mevcut şikâyetler `PROFILE` olur). Backend bu veritabanına karşı başlatıldığı anda Flyway bekleyen **bütün** migration'ları sırayla, tek seferde çalıştırır. MySQL'de DDL transaction içinde değildir; yarıda kalan bir migration geri alınmaz. Bu yüzden aşağıdaki sıra önemlidir.

**Bu belgedeki hiçbir adım benim tarafımdan çalıştırılmadı.** Adım 1–4 veritabanınızı değiştirmez. Adım 5 değiştirir ve **ayrı onayınızı** gerektirir.

## Adım 1: Salt okunur kontroller

```powershell
mysql -u <kullanıcı> -p --table soulm_schema < docs\database\preflight-dev.sql
```

Betik bir `START TRANSACTION READ ONLY` içinde yalnızca `SELECT` çalıştırır (MySQL bu transaction'da her yazmayı reddeder); e-posta, token veya parola değil, yalnızca sayı ve sütun adı yazdırır. Boş bir V1 şemasında denendi, hatasız çalışıyor.

| Sonuç | Beklenen | Değilse |
|---|---|---|
| `flyway_schema_history` | 1 (BASELINE) ve 2 (V2), ikisi de `success = 1` | Başka bir sürüm veya başarısız satır varsa durun ve bana gösterin. |
| `duplicated_values` (V3) | hepsi 0 | V3 UNIQUE anahtarları ekleyemez ve durur. Tekrarlanan kayıtları önce elle çözün. |
| `refresh_tokens_to_revoke` (V3) | herhangi bir sayı | Bilgi: V3 bunların hepsini iptal eder, herkes bir kez yeniden giriş yapar. |
| `birth_dates_to_move` (V4) | herhangi bir sayı | Bilgi: bu üyelerin doğum tarihi tam 18 yıl önceye çekilir (sentetik veri kararınız). |
| `same_table_collisions`, `cross_table_collisions` (V5) | 0 ve 0 | V5 durur. `flyway.md` "Before V5" sorguları hangi adresler olduğunu gösterir; önce çözün. |
| `emails_to_normalise` (V5) | herhangi bir sayı | Bilgi: bu adresler küçük harfe ve boşluksuz hale getirilir. |
| `staff_urls_absolute` (V7) | herhangi bir sayı | Bilgi: tanınan `http(s)://.../uploads/<uuid>` adresleri göreli olur. |
| `typed_image_messages` (V9) | herhangi bir sayı | Bilgi: bunlar fotoğraf mesajı sayılmaz (yazıyla gönderilmiş "resim"); metin olarak görünmeye devam eder. |
| `reset_tokens_without_user` (V11) | 0 | V11 `NOT NULL` yapamaz ve durur. |
| `tokens_of_other_types` | 0 | A11: geliştirici DB'sinde `token.type` `EMAIL_VERIFICATION` da alabiliyor. Böyle satırlar varsa backend onları okuyamaz; durun ve bana gösterin (silmek yıkıcı bir işlemdir, onayınız gerekir). |
| `fcm_tokens_to_copy`, `distinct_tokens` (V12) | herhangi bir sayı | Bilgi: iki sayı farklıysa aynı token iki üyede; V12 ilkini tutar. |
| Son iki sorgu (tablo ve sütunlar) | satır yok | Varsa veritabanı beklenenden farklı biçimlenmiş (elle değişiklik); durun ve bana gösterin. |

## Adım 2: Yedek (deponun dışına)

```powershell
mysqldump -u <kullanıcı> -p --single-transaction --routines --triggers --hex-blob `
  --result-file=C:\Users\fatih\SecureBackups\soulm_schema_before_v3_<tarih>.sql soulm_schema
```

`--hex-blob` konum (`POINT`) verisinin geri yüklenebilmesi, `--result-file` dosyanın baytlarının olduğu gibi yazılması için zorunludur. PowerShell'in `>` yönlendirmesi dosyayı UTF-16'ya çevirir ve yedek geri yüklenemez (bir kez yaşandı). Yedek dosyası hesap verisi içerir: depoya koymayın.

## Adım 3: Yedeğin geri yüklenebildiğini doğrulayın (atılabilir container, sizin DB'nize dokunmaz)

```powershell
docker run -d --name soulm-restore-check -e MYSQL_ROOT_PASSWORD=restore-check -e MYSQL_DATABASE=soulm_schema -p 3309:3306 mysql:8.0
# MySQL açılınca (~20 s):
Get-Content C:\Users\fatih\SecureBackups\soulm_schema_before_v3_<tarih>.sql -Raw | docker exec -i -e MYSQL_PWD=restore-check soulm-restore-check mysql -uroot soulm_schema
docker exec -e MYSQL_PWD=restore-check soulm-restore-check mysql -uroot -e "SELECT COUNT(*) FROM users; SELECT COUNT(*) FROM users WHERE location_point IS NULL;" soulm_schema
```

Beklenen: kullanıcı sayısı asıl veritabanındakiyle aynı, `location_point IS NULL` 0. Hata varsa yedek kullanılamaz; Adım 2'yi tekrarlayın.

## Adım 4: Migration'ların provası (aynı container, kopyanın üzerinde)

Backend'i asıl veritabanı yerine geri yüklenmiş kopyaya karşı başlatın. Bekleyen bütün migration'lar kopyada çalışır; asıl DB'niz değişmez:

```powershell
cd backend
.\mvnw.cmd -q -DskipTests package
# Yalnızca bu PowerShell penceresinde: kopyanın parolası (asıl DB_PASSWORD'ünüz değişmez, pencere kapanınca biter).
$env:DB_PASSWORD = 'restore-check'
$env:SPRING_PROFILES_ACTIVE = 'dev'
java -jar target\backend-0.0.1-SNAPSHOT.jar `
  --spring.datasource.url=jdbc:mysql://localhost:3309/soulm_schema `
  --spring.datasource.username=root `
  --app.firebase.enabled=false
# Komut satırındaki adres application-dev.properties'teki 3306 adresinin önüne geçer: bağlanılan tek DB kopyadır.
```

Beklenen: log'da `Migrating schema ... to version "3"` ... `"14"` ve `Successfully applied 12 migrations`; uygulama açılır. Sonra kopyada:

```powershell
docker exec -e MYSQL_PWD=restore-check soulm-restore-check mysql -uroot -e "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank;" soulm_schema
```

Hepsi `success = 1` olmalı. Bir migration durursa hata mesajını bana gösterin; asıl veritabanınız etkilenmedi. Bitince: `docker rm -f -v soulm-restore-check`.

## Adım 5: Asıl çalıştırma (ayrı onayınızla)

Adım 1 temiz, Adım 3 başarılı ve Adım 4'teki prova başarılıysa backend'i her zamanki gibi (`.\mvnw.cmd spring-boot:run`) başlatmak V3–V14'ü asıl veritabanına uygular. **Bunu ben sizin açık onayınız olmadan yapmayacağım.** Sorun çıkarsa geri dönüş yolu Adım 2'deki yedektir (`flyway repair` değil).

Sonrasında herkes bir kez yeniden giriş yapar (V3); tarayıcı bildirimleri yeniden açıldığında V13'ün cihaz kanıtı istenir.
