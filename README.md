# KeepNotes

![KeepNotes Logo](https://raw.githubusercontent.com/edizdar/KeepNotes/main/app/src/main/ic_launcher-playstore.png)

[![Version](https://img.shields.io/badge/Version-v2.7.3-FBBC04?style=flat-square)](https://github.com/edizdar/KeepNotes/releases/tag/v2.7.3)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/edizdar/KeepNotes/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)
[![Wiki](https://img.shields.io/badge/Docs-GitHub%20Wiki-0EA5E9?style=flat-square)](https://github.com/edizdar/KeepNotes/wiki)

**Notlarınız cihazınızda ve isteğe bağlı olarak kendi Google Drive hesabınızda güvende.**  
*Keep your notes safe offline on your device and optionally synced with your own Google Drive account.*

---

## Ekran Görüntüleri / Screenshots

| Ana Ekran / Home | Yan Menü / Drawer | Editör / Editor | Çizim / Drawing | Rehber / Help |
|:---:|:---:|:---:|:---:|:---:|
| ![Main](https://raw.githubusercontent.com/edizdar/KeepNotes/main/screenshots/01-main.png) | ![Drawer](https://raw.githubusercontent.com/edizdar/KeepNotes/main/screenshots/02-drawer.png) | ![Editor](https://raw.githubusercontent.com/edizdar/KeepNotes/main/screenshots/03-editor.png) | ![Drawing](https://raw.githubusercontent.com/edizdar/KeepNotes/main/screenshots/04-drawing.png) | ![Help](https://raw.githubusercontent.com/edizdar/KeepNotes/main/screenshots/05-help.png) |

---

## Türkçe (TR)

**KeepNotes**, Google Keep tarzı sade arayüzlü, **çevrimdışı öncelikli (offline-first)** ve isteğe bağlı **Google Drive** yedeklemeli modern bir Android not alma uygulamasıdır.

### Öne Çıkan Özellikler
- **Zengin Metin Editörü & Not İçi Arama:** Kalın, italik, altı çizili, üzeri çizili, yazı boyutu, `Sans`/`Serif`/`Mono` yazı tipleri, listeler, hizalama, metin/vurgu renkleri ve uzun not içinde kelime arama.
- **Etkileşimli Yapılacaklar Listesi (Checklist):** Düz metinden tek dokunuşla listeye geçiş ve sürükle-bırak ile madde sıralama.
- **Resim (Boyutlandırma/Hizalama), Çizim Tuvali, Sesli Not ve Dikte:** Galeriden görsel ekleme (EXIF yön düzeltmeli; dokunarak `%15–%100` boyutlandırma, `Sol/Orta/Sağ` hizalama ve silme), dahili el çizimi tuvali, `.m4a` ses kaydı/oynatma ve Türkçe/İngilizce sesli dikte.
- **Hatırlatıcılar & Ana Ekran Widget'ı:** Tarih-saat ve günlük/haftalık tekrarlı bildirimler; hızlı not, liste ve ses kaydı widget'ı.
- **Koyu / Açık Tema ve Çift Dil (`TR` / `EN`):** Kalıcı `Sistem` / `Açık` / `Koyu` tema ve `Türkçe` / `English` dil seçimi.
- **Güvenlik ve Şifreleme:** Tuzlu SHA-256 uygulama kilidi (yalnızca bağlı Google hesabıyla kurtarma), biyometrik/PIN Kilitli Klasör ve diskte **Android Keystore AES-256-GCM** şifreleme.
- **Çevrimdışı Yedekleme ve Dışa Aktarma:** Zip-slip korumalı `.zip` tam yedekleme/geri yükleme; **HTML**, **TXT**, çok sayfalı **PDF** ve **DOCX** dışa aktarma.
- **Çoklu Seçim, Otomatik Başlık, Sıralama/Filtreleme ve Çöp Temizliği:** Toplu sabitleme/renk/arşivleme/silme, başlıksız notlarda ilk cümleden 60 karakterlik otomatik görünüm başlığı, isteğe bağlı kart içerik önizlemesi ve 30 günlük otomatik çöp kutusu temizliği.
- **Kullanım Rehberi, Güncelleme & "Uygulamalarım":** Uygulama içi rehber, GitHub API üzerinden doğrudan `.apk` güncelleme kontrolü ve yalnızca Erol Dizdar'ın Android uygulamalarını listeleyen "Uygulamalarım" mağazası.
- **Çökme Koruması ve Yerel Loglama:** Beklenmedik hatalar `files/logs/` altında tutulur ve sonraki açılışta kullanıcıya bildirilir.

### Reklam ve Gizlilik Bildirimi
- Uygulama ücretsiz olarak sunulur ve **Google AdMob** (`play-services-ads:23.3.0`) aracılığıyla alt Banner ve belirli kaydetme aralıklarında Geçiş (Interstitial) reklamları gösterir.
- `debug` derlemelerinde Google'ın resmi test reklam birimi kimlikleri, `release` derlemelerinde üretim reklam birimi kimlikleri kullanılır.
- Not içerikleriniz geliştirici sunucularına gönderilmez; Google Drive entegrasyonu yalnızca uygulamanın kendi oluşturduğu dosyalara erişen `drive.file` kapsamını kullanır.

### Kurulum ve Kullanım
1. [Releases](https://github.com/edizdar/KeepNotes/releases/tag/v2.7.3) sayfasından `KeepNotes-v2.7.3-android.apk` dosyasını indirin ve isteğe bağlı olarak `SHA256SUMS.txt` ile doğrulayın.
2. APK'yı Android 8.0+ cihazınıza kurun.
3. Google hesabı bağlamadan çevrimdışı kullanabilir veya yan menüden Google Drive yedeklemesini etkinleştirebilirsiniz.
4. Detaylı adım adım kullanım için [GitHub Wiki (Kullanım Rehberi)](https://github.com/edizdar/KeepNotes/wiki/Kullanim-Rehberi-TR) sayfasına bakın.

---

## English (EN)

**KeepNotes** is a modern, **offline-first** Android note-taking app inspired by Google Keep, featuring optional **Google Drive** sync, rich text formatting, checklists, voice notes, drawings, reminders, and encrypted local security.

### Key Features
- **Rich Text Editor & In-Note Search:** Bold, italic, underline, strikethrough, font sizes, `Sans`/`Serif`/`Mono` fonts, lists, alignment, text/highlight colors, and find-in-note search.
- **Interactive Checklists:** One-tap toggle between rich text and checklists with drag-and-drop reordering.
- **Images (Resize/Align), Drawing Canvas, Voice Notes & Dictation:** Photo insertion (with EXIF rotation fix; tap to resize `15%–100%`, align `Left/Center/Right`, or remove), freehand drawing canvas, `.m4a` voice recording/playback, and TR/EN speech-to-text dictation.
- **Reminders & Home Screen Widget:** Date/time reminders with daily/weekly repeat plus quick note, checklist, and voice widget shortcuts.
- **Dark / Light Theme & Bilingual (`TR` / `EN`):** Persistent System/Light/Dark theme and Turkish/English language switching.
- **Security & Encryption:** Salted SHA-256 app password (Google-verified recovery only), biometric/PIN Locked Folder, and **Android Keystore AES-256-GCM** local encryption for locked notes.
- **Offline Backup & Export:** Zip-slip protected full `.zip` backup/restore plus **HTML**, **TXT**, multi-page **PDF**, and **DOCX** export.
- **Multi-Select, Auto Display Title, Sort/Filter & Auto Trash Purge:** Bulk pin/color/archive/trash actions, first-sentence (up to 60 chars) display title for untitled notes, optional card preview toggle, and 30-day automatic trash cleanup.
- **In-App Help, Updater & "My Apps" Store:** Built-in user guide, direct in-app APK update checker via GitHub API, and Android-only "My Apps" store.
- **Crash Guard & Local Logging:** Unexpected errors are logged locally under `files/logs/` with user notification on next launch.

### Ads & Privacy Disclosure
- KeepNotes is free and uses **Google AdMob** (`play-services-ads:23.3.0`) for Banner and Interstitial ads.
- `debug` builds use official Google test ad unit IDs; `release` builds use production unit IDs.
- Note contents are never sent to developer servers. Google Drive sync uses only the `drive.file` scope (accessing only files created by KeepNotes).

### Installation & Source Build
1. Download `KeepNotes-v2.7.3-android.apk` from [Releases](https://github.com/edizdar/KeepNotes/releases/tag/v2.7.3) and optionally verify against `SHA256SUMS.txt`.
2. Install on Android 8.0+ (API 26+).
3. Building from source:
   - Open in Android Studio with JDK 17 and Android SDK 36 (`compileSdk 36`, `targetSdk 36`, `minSdk 26`).
   - Run `./gradlew assembleDebug` (no signing keystore required for debug builds).
   - For Google Drive OAuth, register package name `com.eroldizdar.keepnotes` with your SHA-1 fingerprint in Google Cloud Console.
   - For step-by-step instructions, see the [GitHub Wiki (User Guide)](https://github.com/edizdar/KeepNotes/wiki/User-Guide-EN).

---

## Geliştirici ve Lisans / Developer & License
- **Geliştirici / Developer:** Erol Dizdar
- **Web:** [https://www.eroldizdar.tr](https://www.eroldizdar.tr)
- **GitHub:** [https://github.com/edizdar](https://github.com/edizdar)
- **Değişiklik Günlüğü / Changelog:** [CHANGELOG.md](CHANGELOG.md)
- **Lisans / License:** [MIT License](LICENSE)
