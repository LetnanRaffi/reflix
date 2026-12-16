<div align="center">

# 🎬 Reflix

### Personal Netflix UX Edition

**Zero-friction streaming. Netflix-grade UI. CloudX-powered.**

[![Build APK](https://github.com/LetnanRaffi/reflix/actions/workflows/build-apk.yml/badge.svg)](https://github.com/LetnanRaffi/reflix/actions/workflows/build-apk.yml)

</div>

---

## ⚠️ Disclaimer

Reflix adalah aplikasi streaming pribadi berbasis [CloudX](https://github.com/Radhe-9126/CloudX) (fork CloudStream). Aplikasi ini **tidak menyediakan, menghosting, atau mendistribusikan** sumber video apa pun. Pengguna bertanggung jawab penuh atas ekstensi dan repositori yang dipasang.

---

## ✨ Fitur Utama

### 🚀 Zero-Friction First Launch
- **DNS Cloudflare `1.1.1.1`** aktif otomatis saat instalasi pertama — tanpa buka Settings.
- **Repositori AnimeX & Nonton-Indo** otomatis terdaftar dan seluruh plugin `.cs3` terpasang tanpa interaksi manual.
- **5 profil default** langsung tersedia: Esteban, Maria, Enid, José Lopez, Niños.

### 🎨 Netflix-Grade UI/UX
- **Choose Your Profile** — layar pembuka ala Netflix dengan backdrop, logo ribbon **R**, dan grid avatar.
- **4-Tab Floating Glass Pill Navbar** — Beranda · Cari · My List · My Reflix (frosted glass, capsule mengambang).
- **Hero Billboard** — kartu berbingkai dengan gradasi ambient, tombol **▶ Play** & **+ My List** bertumpuk vertikal.
- **Sticky Transparent Top Bar** — transparan di atas hero, transisi halus ke solid `#000000` saat scroll.
- **Squircle Filter Chips** — Shows · Movies · Anime · Indo.
- **Quick Info Bottom Sheet** — preview sinopsis + tombol Play sebelum masuk halaman detail.

### 📺 Player & Settings
- **Default 2x hold speed** — tekan lama untuk percepatan 2x.
- **Auto subtitle Indonesian** — preferensi bahasa subtitle default `id`.
- **Rotate button** — tombol rotasi layar aktif default.
- **Double-tap to pause** — Netflix-style tap untuk pause/resume.
- **Sembunyikan navbar** otomatis saat buka Settings atau halaman detail.

### 👤 Profil Lokal CloudX
- Penyimpanan profil per-akun: **My List**, **Continue Watching**, riwayat tontonan, dan bookmark terpisah per profil.
- Ganti profil cepat dari tab **My Reflix** (dropdown `Esteban ▾`).
- Tombol **Edit / +** untuk tambah/edit profil (nama + avatar).

### 📱 My List & My Reflix
- **Tab My List** — grid 3 kolom poster dari semua bookmark pengguna, dengan empty state bersih.
- **Tab My Reflix** — header profil + pintasan Downloads + Continue Watching + My List preview + status pustaka.

---

## 📦 Instalasi

1. Download APK terbaru dari tab **Actions** → **Build Debug APK** → Artifacts.
2. Install APK (izinkan install dari sumber tidak dikenal).
3. Buka aplikasi — pilih profil.
4. Selesai. DNS, repo, dan plugin sudah otomatis siap.

---

## 🔧 Build dari Source

```bash
git clone https://github.com/LetnanRaffi/reflix.git
cd reflix
./gradlew assembleDebug
```

APK output: `app/build/outputs/apk/*/debug/*.apk`

**Requirements:** JDK 21+, Android SDK 36, Gradle 9.4.1

---

## 🏗️ Arsitektur

| Komponen | Teknologi |
|---|---|
| Bahasa | Kotlin |
| UI | XML + Material Components + ViewBinding |
| Build | Gradle 9.4.1 + AGP 9.1.1 |
| CI/CD | GitHub Actions (JDK 21 Temurin) |
| Plugin | CloudStream `.cs3` extension ecosystem |
| Networking | OkHttp + DoH Cloudflare |

---

## 📂 Struktur Kunci

```
app/src/main/java/com/lagradost/cloudstream3/
├── CloudStreamApp.kt              # Application.onCreate() — DNS & profile seeding
├── MainActivity.kt                # Repo seeding trigger + floating nav
├── utils/ReflixSeedHelper.kt      # Auto-DNS, auto-repo, default profiles & player prefs
├── ui/home/
│   ├── HomeFragment.kt            # Ambient gradient + sticky top bar
│   ├── QuickInfoBottomSheet.kt    # Netflix-style quick preview sheet
│   └── HomeScrollTransformer.kt   # ViewPager parallax (no ghosting)
├── ui/mylist/MyListFragment.kt    # My List tab (bookmark grid)
├── ui/library/LibraryFragment.kt  # My Reflix tab (profile + downloads + history)
└── ui/account/                    # Choose Your Profile + account management
```

---

## 🤝 Credits

- **[CloudStream](https://github.com/recloudstream/cloudstream)** — original open-source project.
- **[CloudX](https://github.com/Radhe-9126/CloudX)** — fork base by Radhe-9126.
- **AnimeX** & **Nonton-Indo** — repositori ekstensi komunitas.

Reflix dibangun di atas karya mereka untuk pengalaman streaming pribadi.

---

## 📄 License

Same open-source license as the original CloudStream project. See **LICENSE** file.
