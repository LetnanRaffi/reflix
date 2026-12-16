# Product Requirements Document (PRD)

**Project Name:** Reflix — Personal Netflix UX Edition\
**Base Repository:** `https://github.com/Radhe-9126/CloudX`\
**Target Platform:** Android (Kotlin / XML & Material Components)\
**Build Type:** Personal / Private Custom Build

---

## 1. Executive Summary & Objective

Memodifikasi basis kode **CloudX** (fork CloudStream) menjadi aplikasi *streaming* pribadi bernama **Reflix** yang memiliki **pengalaman pengguna (UX) dan antarmuka (UI) identik dengan aplikasi Netflix terbaru**. Proyek ini berfokus pada *zero-friction setup* (otomatisasi DNS & ekstensi saat instalasi awal), rebranding visual penuh (nama & logo pita merah **R**), layar pembuka pemilihan profil (*Choose Your Profile*), serta adaptasi *Floating Glass Pill Navbar* yang fungsional sesuai fitur asli CloudX.

### Core Goals

1. **Zero-Friction First Launch:** Aplikasi langsung siap pakai begitu diinstal tanpa perlu membuka *Settings* atau *Extensions* (otomatis aktif DNS `1.1.1.1` dan terpasang repo `AnimeX` + `nonton-indo`).
2. **Authentic "Reflix" Rebranding:** Mengganti identitas aplikasi menjadi **Reflix** dengan ikon huruf **R** merah bergaya pita lipat (*ribbon style*) ala Netflix di atas latar hitam OLED.
3. **Functional 4-Tab Floating Glass Navbar:** Menghadirkan navigasi kapsul mengambang (*frosted glass*) di bagian bawah dengan 4 tab fungsional bawaan CloudX (**Home**, **Search**, **Downloads**, **My Reflix**) tanpa memaksakan tab kosong yang tidak didukung ekstensi.

---

## 2. Functional Requirements (System & Automation)

### FR-01: Auto-Enable Cloudflare DNS (`1.1.1.1`)

* **Deskripsi:** Saat aplikasi pertama kali dibuka (*cold boot* pertama pasca-instalasi), sistem wajib mengaktifkan *DNS-over-HTTPS* (DoH) Cloudflare (`1.1.1.1`) secara otomatis.
* **Prioritas Eksekusi:** Dijalankan paling awal di `Application.onCreate()` atau baris pertama `MainActivity.onCreate()` **sebelum** `OkHttpClient` diinisialisasi agar permintaan jaringan awal tidak terblokir ISP.
* **Behavior:** Hanya diterapkan jika kunci preferensi DNS (`dns_pref` atau kunci setara di `SharedPreferences`) belum pernah diatur oleh pengguna.

### FR-02: Dual-Repo Auto-Seed & Auto-Install (`AnimeX` & `nonton-indo`)

* **Deskripsi:** Aplikasi otomatis mendaftarkan kedua repositori ekstensi dan langsung mengunduh seluruh plugin (`.cs3`) di dalamnya pada saat *first launch*.
* **Target Repository URLs:**
  1. **AnimeX:** `https://raw.githubusercontent.com/Asm0d3usX/AnimeX/builds/repo.json`
  2. **Nonton-Indo:** `https://raw.githubusercontent.com/ExtremeBoyGG/nonton-indo/builds/repo.json`
* **Alur Eksekusi (`Dispatchers.IO`):**
  1. Cek *flag* lokal (`is_reflix_default_repos_seeded_v1`). Jika `true`, lewati proses.
  2. Tambahkan kedua objek `RepositoryData` ke penyimpanan lokal `RepositoryManager` (`REPOSITORIES_KEY`) tanpa duplikasi URL.
  3. Jalankan `RepositoryManager.parseRepository(url)` dan panggil `PluginManager` untuk otomatis mengunduh dan memuat ekstensi tersebut agar katalog langsung muncul di beranda.
  4. Simpan *flag* `is_reflix_default_repos_seeded_v1 = true`.

---

## 3. UI/UX Design Specifications

### 3.1 Rebranding & Color Palette Tokens

* **App Name:** `Reflix` (mengganti semua string `CloudX` pada `strings.xml` dan judul header).
* **App Icon & Logo:** Huruf **R** merah tebal bergaya pita lipat 3D (*ribbon fold*) khas logo Netflix di atas latar belakang hitam pekat.

| Token | Hex Code | Penggunaan |
| :--- | :--- | :--- |
| `bg_primary` | `#000000` | Latar belakang utama layar (OLED Pure Black) |
| `bg_surface` | `#141414` | Kartu kontainer (*Downloads Card*, *My List Card*) |
| `bg_glass_nav` | `#CC1E1E1E` | Latar belakang *Floating Pill Navbar* (*frosted/blur*) |
| `bg_pill_active` | `#33FFFFFF` | Sorotan kapsul aktif pada *Bottom Navbar* |
| `bg_profile_edit` | `#262A34` | Kotak tombol *Edit* pada layar *Choose Your Profile* |
| `accent_reflix_red` | `#E50914` | Logo **R**, *progress bar* tontonan, *badge* `TOP 10` |
| `btn_primary_bg` | `#FFFFFF` | Tombol utama **Play** (teks & ikon `#000000`) |
| `btn_secondary_bg` | `#33FFFFFF` | Tombol sekunder **+ My List** (teks & ikon `#FFFFFF`) |
| `border_hairline` | `#26FFFFFF` | Garis tepi tipis pada *Hero Card*, *Filter Chips*, & *Navbar* |
| `text_primary` | `#FFFFFF` | Judul kategori, nama profil, teks tombol sekunder |
| `text_secondary` | `#B3B3B3` | Sub-teks deskripsi, tab tidak aktif, metadata |

---

### 3.2 Entry Flow: "Choose Your Profile" Screen

Menjadi layar gerbang pertama yang muncul saat aplikasi dibuka (*cold launch*), menggantikan panel `Ganti akun` yang sebelumnya berada di bagian bawah beranda CloudX:

1. **Top Half — Full-Bleed Featured Artwork & Logo R:**
   * Menampilkan *backdrop* unggulan berukuran penuh di bagian atas layar yang memudar halus ke gradasi hitam pekat di bagian bawah.
   * Menampilkan logo pita merah **R** dan teks **REFLIX** di bagian tengah atas gradasi.
2. **Bottom Half — Profile Grid (`Choose Your Profile`):**
   * Judul rata tengah: **Choose Your Profile** (`16sp`–`18sp` Bold, `#FFFFFF`).
   * **Grid 3 Kolom:**
     * Kartu avatar persegi membulat (`width: 84dp`, `height: 84dp`, `cornerRadius: 12dp`) dengan nama profil di bawahnya (`13sp` Bold).
     * Mendukung *badge* `kids` di pojok kanan bawah avatar (dapat dipakai untuk mode khusus anime/animasi).
     * Slot terakhir berisi tombol **Edit** berbentuk kotak membulat (`#262A34`) dengan ikon pensil putih untuk mengelola profil lokal CloudX.
3. **Transition Behavior:**
   * Mengetuk profil langsung mengaktifkan *account/profile ID* tersebut pada sistem lokal CloudX (memuat *Continue Watching*, *Bookmarks/My List*, dan riwayat tontonan profil tersebut) lalu masuk ke **Home Screen**.

---

### 3.3 Navigation Architecture: 4-Tab Floating Glass Pill Navbar

Menggantikan navigasi lama CloudX dengan *floating bottom bar* bergaya kapsul mengambang yang 100% terhubung ke fragment asli CloudX:

* **Container Style:** Lebar penuh dengan `marginHorizontal: 12dp`, `marginBottom: 8dp`, `cornerRadius: 999dp`, latar `#CC1E1E1E` (*frosted blur*), dan *border* `1dp` warna `#33FFFFFF`.
* **Active Indicator:** Tab aktif dibungkus kapsul dalam (`cornerRadius: 999dp`, latar `#33FFFFFF`) dengan ikon dan label `#FFFFFF`.
* **4 Tab Utama (Disesuaikan dengan CloudX):**
  1. **Home (`HomeFragment`):** Beranda utama katalog tontonan.
  2. **Search (`SearchFragment`):** Halaman pencarian global lintas ekstensi (`AnimeX` & `nonton-indo`) + chip genre cepat.
  3. **Downloads (`DownloadFragment`):** Akses langsung ke daftar unduhan offline untuk menonton tanpa internet.
  4. **My Reflix (`LibraryFragment` + Profil):** Pusat profil pribadi, riwayat *Continue Watching*, *My List*, ganti akun cepat, dan pintasan *Settings*.

---

### 3.4 Screen Specifications

#### A. Home Screen (`HomeFragment`)

1. **Sticky Top Header & Ambient Gradient:**
   * **Top Row:** Logo **R** merah di sisi kiri + teks tebal putih **Home** (`22sp`), serta ikon garis **Notifications/Extensions** di sisi kanan.
   * **Filter Row (Squircle Chips):** Baris horizontal di bawah header berisi tombol berbentuk *squircle* (`cornerRadius: 12dp`, latar `#26FFFFFF`, *border* `#33FFFFFF`) untuk menyaring konten: **Shows**, **Movies**, **Anime**, dan **Indo**.
   * **Scroll Behavior:** Menyatu dengan *ambient gradient* yang mengekstrak warna dominan poster utama (*Palette API*) saat di atas, dan berubah menjadi solid `#000000` saat di-scroll ke bawah.
2. **Framed Hero Billboard:**
   * Kartu poster berbingkai (`marginHorizontal: 16dp`, `cornerRadius: 16dp`, *border* `1dp` `#26FFFFFF`).
   * **Overlay Bawah (di dalam kartu):** Gradasi hitam pekat, judul tontonan bergaya *display* tebal di tengah, baris tag genre berpemisah titik (`Comedy • Animation • Indonesia`), serta **2 tombol penuh yang ditumpuk vertikal (Stacked Buttons)**:
     * Atas: **▶ Play** (putih solid `#FFFFFF`, ikon & teks hitam, tinggi `44dp`, `cornerRadius: 6dp`).
     * Bawah: **+ My List** (abu-abu transparan `#33FFFFFF`, ikon & teks putih, tinggi `44dp`, `cornerRadius: 6dp`).
3. **Poster Carousels (Horizontal Lists):**
   * Judul kategori rata kiri (`18sp` Bold, `#FFFFFF`) dengan jarak antar-poster rapat (`8dp`).
   * **Poster Card:** Rasio ketat `2:3`, `cornerRadius: 8dp`, **tanpa teks judul** di bawah gambar, mendukung pita merah `TOP 10` di pojok kiri atas.

#### B. My Reflix Screen (`LibraryFragment`)

1. **Header Profil:** Avatar kotak membulat (`cornerRadius: 6dp`) + nama profil aktif dengan ikon *dropdown* `▼` (untuk kembali ke layar *Choose Your Profile* / ganti akun cepat) + ikon pintasan **Settings** di kanan.
2. **Downloads Shortcut Card:** Kartu kontainer gelap (`#141414`, `cornerRadius: 12dp`) yang mengarah ke tab **Downloads**.
3. **Continue Watching Carousel:**
   * Kartu poster `2:3` dengan tombol *Play* bulat transparan di tengah dan *progress bar* merah (`#E50914`) di batas bawah gambar.
   * **Action Footer Menyatu (`#1A1A1A`):** Bilah bawah kartu dengan sudut bawah membulat, berisi ikon `(i)` Info di kiri dan ikon menu `⋮` di kanan.
4. **My List Card:** Kartu kontainer gelap berisi tombol kapsul penuh **Browse to Add to My List**.

---

## 4. Technical Mapping (CloudX Codebase)

| Komponen / Fitur | Target File / Package di `Radhe-9126/CloudX` |
| :--- | :--- |
| **App Rebranding ("Reflix" & Logo R)** | `app/src/main/res/values/strings.xml`, `mipmap-*/ic_launcher*`, `drawable/ic_reflix_logo.xml` |
| **DNS `1.1.1.1` & Dual-Repo Seeding** | `com.lagradost.cloudstream3.MainActivity.kt` & `AcraApplication.kt` |
| **Repository & Plugin Logic** | `com.lagradost.cloudstream3.plugins.RepositoryManager.kt` & `PluginManager.kt` |
| **Choose Your Profile Entry Screen** | `MainActivity.kt` + Layout baru `fragment_profile_selector.xml` (terhubung ke profil lokal CloudX) |
| **Color & Theme Tokens** | `app/src/main/res/values/colors.xml` & `styles.xml` |
| **4-Tab Floating Pill Bottom Navbar** | `app/src/main/res/layout/activity_main.xml` |
| **Home Layout, Top Bar & Hero Card** | `fragment_home.xml`, `home_main_poster.xml`, `HomeFragment.kt`, `HomeParentItemAdapter.kt` |
| **Carousel Poster `2:3`** | `home_result_grid.xml` & `HomeChildItemAdapter.kt` |
| **My Reflix & Continue Watching** | `fragment_library.xml` & `home_result_grid_expanded.xml` |

---

## 5. Acceptance Criteria (Checklist Selesai)

* \[ \] Nama aplikasi dan launcher icon tampil sebagai **Reflix** dengan logo huruf **R** merah bergaya pita Netflix.
* \[ \] Instalasi APK baru langsung mengaktifkan DNS Cloudflare (`1.1.1.1`) tanpa membuka *Settings*.
* \[ \] Kedua repositori (`AnimeX` dan `nonton-indo`) otomatis terdaftar dan seluruh plugin di dalamnya terpasang saat *first boot*.
* \[ \] Saat aplikasi dibuka, pengguna langsung disambut layar **Choose Your Profile** dengan *full-bleed backdrop*, logo **Reflix**, dan grid profil + tombol **Edit**.
* \[ \] Navigasi bawah menggunakan *4-Tab Floating Glass Pill Navbar* (**Home**, **Search**, **Downloads**, **My Reflix**) yang responsif dan fungsional.
* \[ \] Beranda menampilkan *Sticky Top Bar*, *Squircle Filter Chips*, *Ambient Gradient* dinamis dari poster utama, serta *Framed Hero Card* dengan tombol **Play** dan **+ My List** yang ditumpuk vertikal.
* \[ \] Fitur pindah profil cepat, **Continue Watching**, **My List**, dan pintasan **Settings** terpusat di tab **My Reflix**.