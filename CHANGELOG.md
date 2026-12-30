# Changelog — KeepNotes

All notable changes to this project will be documented in this file.

## [v2.7.3] — 2026-12-31

### Yeni Özellikler / New Features
- **TR:** Not içindeki fotoğraf ve çizimlere dokunarak boyutlandırma (`%15–%100` kaydırıcı ve `%25`/`%50`/`%75`/`%100` hızlı seçim), hizalama (`Sol`/`Orta`/`Sağ`) ve kaldırma özelliği eklendi (`KeepNotesImg` JS köprüsü).
- **EN:** Added tap-to-resize (`15%–100%` slider and `25%`/`50%`/`75%`/`100%` presets), alignment (`Left`/`Center`/`Right`), and removal for embedded photos and drawings (`KeepNotesImg` JS bridge).

### Hata Düzeltmeleri / Bug Fixes
- **TR:** Başlıksız notların ana ekranda boş kart olarak görünmesi giderildi; başlık boşsa ilk cümleden en fazla 60 karakter gösterilir (`NoteTitleHelper`), kullanıcı başlığı girildiyse asla değiştirilmez.
- **EN:** Fixed untitled notes appearing as blank cards; when no title is entered, up to 60 characters of the first sentence are shown (`NoteTitleHelper`) without ever modifying explicit user titles.
- **TR:** Eklenen fotoğraflarda `ExifInterface` ile `90°`/`180°`/`270°` yön düzeltmesi eklendi; çizim eklendikten sonra geçici `draw_*.png` dosyaları temizleniyor.
- **EN:** Added `ExifInterface` orientation rotation (`90°`/`180°`/`270°`) for inserted photos and cleaned up temporary `draw_*.png` files after embedding.
- **TR:** `RichEditor`'ün bıraktığı `<br>`/`<div><br></div>` kaynaklı hayalet boş not kayıtları engellendi (yalnızca görsel içeren notlar korunur); `onPause()` sırasında bekleyen otomatik kayıt tamamlanır.
- **EN:** Prevented ghost empty notes from leftover `<br>`/`<div><br></div>` HTML while preserving image-only notes; flushed pending auto-save in `onPause()`.
- **TR:** Ana ekran araması ham HTML/Base64 yerine düz metinde yapılır; `A–Z` sıralaması görünen başlığı kullanır.
- **EN:** Updated note search to match plain text instead of raw HTML/Base64 and updated `A–Z` sorting to use the resolved display title.
- **TR:** `NoteExporter` (HTML/TXT/PDF/DOCX) ve `ReminderScheduler` içindeki sabit Türkçe metinler ve tarih dili TR/EN uyumlu hale getirildi; başlıksız notlarda görünen başlık kullanılır.
- **EN:** Localized hardcoded Turkish strings and date formatting in `NoteExporter` (HTML/TXT/PDF/DOCX) and `ReminderScheduler` for TR/EN parity, using the resolved display title for untitled notes.

### İyileştirmeler / Improvements
- **TR:** `values/strings.xml` ve `values-tr/strings.xml` 260/260 tam anahtar eşleşmesine ulaştı; HTML dışa aktarmada `.content img` CSS'ine `height: auto;` eklendi; `.kotlin/` `.gitignore` içine alındı.
- **EN:** Reached 260/260 TR/EN string key parity; added `height: auto;` to `.content img` in HTML exports; added `.kotlin/` to `.gitignore`.

## [v2.7.2] — 2026-12-31

### Yeni Özellikler / New Features
- **TR:** Kalıcı `Sistem` / `Açık` / `Koyu` tema desteği (`values-night/` ve koyu not renk paleti).
- **EN:** Persistent `System` / `Light` / `Dark` theme support (`values-night/` and adaptive dark note color palette).
- **TR:** Kalıcı `Türkçe (TR)` / `English (EN)` uygulama içi dil seçimi (246/246 tam anahtar eşleşmesi).
- **EN:** Persistent in-app `Türkçe (TR)` / `English (EN)` language selector (246/246 full key parity).
- **TR:** Galeriden resim ekleme, dahili çizim tuvali (`DrawingActivity`), Türkçe/İngilizce sesli dikte ve not içi arama (`findAllAsync`).
- **EN:** Gallery image insertion, built-in drawing canvas (`DrawingActivity`), TR/EN voice dictation, and in-note search (`findAllAsync`).
- **TR:** Yapılacaklar listesinde sürükle-bırak sıralama (`ItemTouchHelper`).
- **EN:** Drag-and-drop checklist reordering (`ItemTouchHelper`).
- **TR:** Tarih, saat ve günlük/haftalık tekrarlı hatırlatıcı bildirimleri ile hızlı not/liste/ses ana ekran widget'ı.
- **EN:** Date/time reminders with daily/weekly repeat notifications plus a quick-capture home screen widget.
- **TR:** Zip-slip korumalı tam çevrimdışı `.zip` yedekleme / geri yükleme (`BackupManager`).
- **EN:** Zip-slip protected full offline `.zip` backup and restore (`BackupManager`).
- **TR:** Çoklu seçim çubuğu (toplu sabitleme, renk, arşivleme, silme), sıralama/filtreleme, kart içerik önizleme ayarı ve 30 günlük otomatik çöp kutusu temizliği + "Çöpü Boşalt".
- **EN:** Multi-select bulk actions (pin, color, archive, trash), sorting/filtering, optional card preview toggle, 30-day automatic trash purge, and "Empty Trash".
- **TR:** Uygulama içi Kullanım Rehberi (`HelpActivity`), GitHub API tabanlı uygulama içi APK güncelleme kontrolü (`UpdateManager`) ve yalnızca Android `.apk` uygulamalarını listeleyen "Uygulamalarım" mağazası (`MyAppsActivity`).
- **EN:** In-app Help & User Guide (`HelpActivity`), GitHub API in-app APK updater (`UpdateManager`), and Android-only "My Apps" store (`MyAppsActivity`).
- **TR:** Diskte Android Keystore AES-256-GCM ile şifrelenen Kilitli Klasör notları (`NoteCrypto`) ve yerel çökme/hata loglama (`CrashLogger`).
- **EN:** Android Keystore AES-256-GCM local encryption for Locked Folder notes (`NoteCrypto`) and local crash/error logging (`CrashLogger`).

### Hata Düzeltmeleri / Bug Fixes
- **TR:** `AndroidManifest.xml` içine eksik `RECORD_AUDIO` izni eklendi; kullanılmayan depolama/galeri izinleri temizlendi.
- **EN:** Added missing `RECORD_AUDIO` permission to `AndroidManifest.xml` and removed unused storage/media permissions.
- **TR:** Google Sign-In akışına `DriveScopes.DRIVE_FILE` kapsamı eklendi; "Şifremi Unuttum" ile doğrulamasız kilit atlatma açığı kapatıldı.
- **EN:** Added `DriveScopes.DRIVE_FILE` scope to Google Sign-In and fixed unverified App Lock recovery bypass.
- **TR:** Başlıksız yapılacaklar listesi/sesli notların kaydedilmeden atılması, editörde Arşiv/Kilit açma ters mantığı, bağlantısız `Sans`/`Serif`/`Mono` yazı tipi düğmeleri ve etiket silme sonrası liste yenilememe hataları giderildi.
- **EN:** Fixed dropping untitled checklist/voice notes, inverted Archive/Lock toggle in editor, unwired `Sans`/`Serif`/`Mono` font buttons, and stale label list after deletion.
- **TR:** `DriveManager` içinde hesap değişiminde `folderId` sıfırlama, `nextPageToken` sayfalaması, HTTP 404 yeniden oluşturma, tombstone ile çevrimdışı silinen notların geri gelmemesi, yerel ses dosyası silme ve path traversal koruması eklendi.
- **EN:** Added `folderId` reset on account switch, `nextPageToken` pagination, HTTP 404 recreate, offline deletion tombstones, local audio cleanup, and path traversal protection in `DriveManager`.
- **TR:** `NoteExporter` içine kontrol listesi ve ses kaydı desteği, çok sayfalı PDF, HTML/XML escape ve `<script>` temizliği eklendi.
- **EN:** Added checklist and audio export support, multi-page PDF generation, HTML/XML escaping, and `<script>` stripping in `NoteExporter`.
- **TR:** `Samsung_Galaxy_S26` emülatör testinde bulunan açık tema beyaz durum çubuğu ikonları (`windowLightStatusBar`) ve eksik 4 noktalı `ic_palette.xml` simgesi düzeltildi.
- **EN:** Fixed invisible light-mode status bar icons (`windowLightStatusBar`) and missing 4-dot cutouts in `ic_palette.xml` caught during emulator testing.

### İyileştirmeler / Improvements
- **TR:** İmzalama bilgileri `app/build.gradle` dosyasından çıkarılıp gitignore'lu `keystore.properties` dosyasına taşındı.
- **EN:** Moved release signing configuration out of `app/build.gradle` into gitignored `keystore.properties`.
- **TR:** AdMob reklam birimleri `debug` (Google resmi test ID'leri) ve `release` (üretim ID'leri) olarak `resValue` ile ayrıldı.
- **EN:** Separated AdMob unit IDs via `resValue` between `debug` (official Google test IDs) and `release` (production IDs).
- **TR:** Şifre ve PIN depolaması tuzlu SHA-256 hash yapısına geçirildi (eski düz metin değerlerle geriye dönük uyumlu); `allowBackup="false"` yapıldı.
- **EN:** Migrated app password and PIN storage to salted SHA-256 hashing (backward-compatible with legacy values) and set `allowBackup="false"`.
- **TR:** Çoklu seçim toplu işlemleri tek sıralı coroutine'e alındı; `BackupManager` geri yükleme sırasında kilitli not şifrelemesi, tombstone temizliği ve hatırlatıcı yeniden planlama eklendi; `UpdateManager` kurulum öncesi `canRequestPackageInstalls()` kontrolü eklendi.
- **EN:** Serialized multi-select bulk updates, added locked-note re-encryption / tombstone clearing / reminder rescheduling on backup restore, and added `canRequestPackageInstalls()` check in `UpdateManager`.
- **TR:** Ölü `SplashActivity.kt`, `activity_splash.xml` ve yanlış konumdaki `ui/editor/provider_paths.xml` kaldırıldı.
- **EN:** Removed unused `SplashActivity.kt`, `activity_splash.xml`, and stray `ui/editor/provider_paths.xml`.

## [v2.2] — 2026-03-15
- **TR / EN:** İlk yayınlanan sürüm (Google Drive senkronizasyonu, zengin metin editörü, yapılacaklar listesi, sesli notlar, etiketler ve kilit).
