# Changelog — KeepNotes

All notable changes to this project will be documented in this file.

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
