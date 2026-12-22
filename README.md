# 3Play V2 Remote — Android WebView APK (GitHub Actions)

Project Android WebView siap build via **GitHub Actions** tanpa Android Studio. Mendukung **Android 4.4.4 KitKat (API 19)** hingga **Android 14/15 (API 34)**.

## Fitur Utama
- **Layar Awal Operator**: Tombol **Scan QR Room**, input **IP STB** & **MAC Address** (tanpa kode ruangan manual dan tanpa nilai contoh), serta **Mode Demo / Offline**.
- **Full-Screen WebView**: Tanpa address bar / toolbar browser, dilengkapi **pull-down-to-refresh** (`SwipeRefreshLayout`).
- **Tombol `Close Sesi` Mengambang**: Ukurannya ringkas dan bisa digeser (drag) sehingga tidak menutupi menu ataupun memperkecil area WebView.
- **Native Android HTTP Bridge (`window.AndroidBridge`)**: Request HTTP LAN ke STB H81 (`:8080/Api/...`) dikirim melalui `HttpURLConnection` bawaan Android sehingga **bebas blokir CORS**.
- **Offline HTML5 ES5 (`app/src/main/assets/index.html`)**: Kompatibel dengan WebView Chrome 30 di Android 4.4.4, mencakup kontrol remote, mixer/lampu, pencarian lagu, favorit, **API Probe**, impor database CSV/JSON ber-encoding **GBK/UTF-8**, validasi MAC Whitelist/Blacklist lokal, dan log protokol.
- **Endpoint STB H81 yang sudah dipetakan** (dari analisis `libapp.so`):
  - `Player/GetStatus`, `Player/SetStatus`, `Player/SwitchNext`, `Player/Replay`
  - `VodList/GetAllData`, `VodList/AddTask`, `VodList/DelTask`, `VodList/TopTask`, `VodList/Clear`, `VodList/Random`
  - `SoundLight/SetStatus`
  - `Song/SearchSong`, `Song/SearchSongById`, `Song/SearchSongBySinger`, `Song/SearchSinger`
  - `Favorite/GetAllData`, `Favorite/Append`, `Favorite/Remove`

## Cara Build APK via GitHub Actions
1. Ekstrak file ZIP ini.
2. Buat repository baru di GitHub (private atau public).
3. Upload **seluruh isi folder** `3PlayV2-Remote-Android/` (termasuk folder `.github/workflows/build-apk.yml`) ke branch `main`.
4. Buka tab **Actions** pada repository GitHub. Workflow **Build 3Play V2 Remote APK** akan berjalan otomatis.
5. Setelah selesai (tanda centang hijau), buka run tersebut → bagian **Artifacts** → unduh **`3PlayV2-Remote-APK`** (berisi `3PlayV2-Remote-debug.apk` dan `3PlayV2-Remote-release.apk` yang sudah ditandatangani dan siap install).

## Kustomisasi Nama & Ikon Aplikasi
- **Nama APK**: Edit `app/src/main/res/values/strings.xml` bagian `<string name="app_name">...</string>`.
- **Package ID**: Edit `namespace` dan `applicationId` di `app/build.gradle`.
- **Ikon APK**: Ganti file `ic_launcher.png` di dalam `app/src/main/res/mipmap-mdpi/` hingga `mipmap-xxxhdpi/` (`48`, `72`, `96`, `144`, `192` px).

## Pengujian via Browser Laptop (Opsional)
Jika membuka `app/src/main/assets/index.html` langsung di Chrome PC dan terkena CORS saat akses STB H81, jalankan:
```bash
python3 tools/bridge_proxy.py
```
lalu ubah mode di tab **Pengaturan & Log** menjadi **Live via PC Proxy (bridge_proxy.py)**.
