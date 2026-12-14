# Marka — Document Processing & Markdown Engine

**Versi 1.9.0** menjadikan registri converter sebagai jalur produksi utama, menambahkan konversi arsip ZIP per entri, dan memperkuat keluaran Markdown untuk analisis mesin sesuai prinsip Microsoft MarkItDown.

## Arsitektur pemrosesan 1.9.0

- `DocumentInput` dan `DocumentInputValidator` menyediakan kontrak input, pemeriksaan nama file, serta batas ukuran awal.
- `DocumentFormatDetector` memprioritaskan signature biner, lalu memeriksa ekstensi dan MIME type. Konflik yang terdeteksi ditolak, bukan diam-diam diproses sebagai format lain. Container ZIP dikenali sebagai container; ekstensi Office/EPUB digunakan untuk klasifikasi lanjutan.
- `DocumentConverter`, `ConverterManager`, dan `ExtractedDocument` sekarang menjadi jalur produksi. Registri memilih converter berdasarkan format dan prioritas, mengembalikan metadata/peringatan, dan mempertahankan pembatalan proses saat fallback. Fallback teks mempertahankan sumber mentah sebagai code block bila parser terstruktur gagal.
- `DocumentProcessingEngine` menghasilkan model `DocumentResult` yang memuat ID, judul, format sumber, Markdown, metadata, status, peringatan, dan durasi.
- `MarkdownNormalizer` menormalkan line ending, trailing whitespace, dan baris kosong tanpa meratakan heading atau paragraf. Normalisasi diterapkan pada output konversi.
- Pintu masuk konversi aplikasi menjalankan validasi ukuran dan pemeriksaan signature sebelum parser lama dipanggil. Batas streaming 64 MB dan batas arsip yang sudah ada tetap berlaku.

## Batas cakupan pada 1.9.0

Adapter Android per kelompok format aktif melalui registri. Beberapa parser masih berbagi dispatcher internal `convertLegacy` dan belum seluruhnya dipisahkan menjadi modul parser mandiri. Marka mengikuti prinsip arsitektur dan keluaran MarkItDown, bukan klaim kompatibilitas 1:1 atau dukungan semua format Microsoft. ZIP kini diproses per entri dengan batas 100 entri, 16 MB per entri yang diproses, dan 64 MB total data dekompresi. OCR tetap memakai ML Kit lokal untuk gambar/PDF scan; transkripsi audio, ekstraksi YouTube/URL, OCR Vision AI, dan dukungan DOC/XLS/PPT biner lama belum menjadi fitur aplikasi. Tidak ada pengunggahan dokumen ke layanan AI.



Marka 1.9.0 adalah aplikasi Android native untuk mengubah dokumen, teks, source code, gambar, audio, dan video menjadi dokumen Markdown (`.md`) secara lokal di perangkat. Beberapa file dari berbagai format dapat diproses dalam satu antrean, ditinjau per file, lalu digabungkan secara opsional menjadi satu dokumen dengan daftar isi.

## Riwayat dan pencarian pada 1.9.0

- Hasil konversi dan isi Markdown disimpan di direktori privat aplikasi, bukan cache sementara, sehingga tetap tersedia setelah aplikasi ditutup atau perangkat dimulai ulang.
- Riwayat dibatasi hingga 100 hasil terbaru untuk mengendalikan penggunaan penyimpanan. Hasil yang lebih lama dihapus bersama berkas Markdown terkait ketika batas terlampaui.
- Indeks riwayat divalidasi saat dipulihkan: hanya berkas di direktori riwayat aplikasi yang diterima. Berkas yatim yang tidak lagi tercatat dibersihkan.
- Daftar hasil dapat dicari berdasarkan nama file atau format.
- Tombol **Hapus hasil** menghapus riwayat dan isi Markdown lokal yang terkait.

## Alur penggunaan

1. Tekan **Pilih file**, kemudian pilih satu atau beberapa file.
2. Periksa antrean file dan hapus file yang tidak ingin dikonversi.
3. Tekan **Konfirmasi & mulai konversi**. File diproses berurutan untuk mengendalikan penggunaan memori.
4. Periksa hasil setiap file. Tombol **Lihat Markdown** menampilkan isi hasil; tombol ekspor menyimpan file tersebut.
5. Untuk satu dokumen gabungan, tekan **3. Gabungkan & simpan satu file .md**. Semua hasil yang berhasil akan disatukan dengan daftar isi dan bagian terpisah per sumber. Penggabungan bersifat opsional.
6. Folder keluaran dapat dipilih satu kali. Izin folder disimpan dan digunakan kembali. Tanpa folder keluaran, Android akan meminta lokasi saat hasil diekspor.

Tombol ikon **?** di bagian atas aplikasi membuka panduan penggunaan dan daftar format yang diambil langsung dari registri format aplikasi. Dengan demikian, daftar format pada panduan mengikuti registri yang digunakan konverter.

## Aturan nama hasil

- Setiap file sumber mempertahankan nama dasarnya; hanya ekstensi yang diganti menjadi `.md`. Contoh: `laporan-akhir.pdf` menjadi `laporan-akhir.md`.
- Jika file dengan nama sama sudah ada di folder tujuan, Marka menambahkan akhiran angka agar hasil lama tidak ditimpa, misalnya `laporan-akhir (2).md`.
- Dokumen gabungan dari beberapa sumber dinamai `gabungan-namafile-pertama.md`. Jika hanya ada satu sumber, nama dasarnya tetap sama.

## Format yang didukung

### Arsip
- ZIP: setiap entri dengan format yang didukung dikonversi melalui pipeline yang sama; entri tidak dikenal dilewati dengan peringatan.

### Dokumen dan e-book
- PDF berbasis teks
- DOCX
- ODT
- XLSX
- PPTX
- ODS
- ODP
- EPUB
- Jupyter Notebook (`.ipynb`)

### Teks, data, konfigurasi, dan subtitle
- TXT, MD, Markdown, MDX, LOG
- CSV, TSV
- JSON, JSONC, JSONL, NDJSON
- HTML, HTM, XHTML
- YAML, YML, TOML, INI, PROPERTIES, CONF, CFG, ENV
- XML, SVG, RTF, EML, MHTML, ICS, VCF
- SRT, VTT, ASS, SSA, LRC, M3U, PLS
- reStructuredText (RST), AsciiDoc (ADOC), TeX

### Source code
- Python, JavaScript, MJS, CJS, TypeScript, JSX, TSX
- Java, Kotlin, C, C++, C#, PHP, Go, Rust, Swift
- CSS, SCSS, SASS, LESS, Shell, Bash, BAT, PowerShell
- SQL, Ruby, R, Lua, Dart, Scala, Groovy, Gradle, Vue, Svelte

### Gambar dan foto
- JPG/JPEG, PNG, WebP, BMP, GIF, TIFF, HEIC/HEIF, AVIF

### Audio
- MP3, M4A/M4B, AAC, WAV, OGG/OGA, Opus, FLAC, AMR, WMA, AIFF/AIF, CAF, 3GA

### Video
- MP4, M4V, MKV, WebM, MOV, AVI, 3GP/3G2, TS/M2TS, MPEG/MPG/MPE, M2V, VOB, FLV, F4V, WMV, ASF

Deteksi format menggunakan kombinasi signature file, MIME dari Android, dan ekstensi. Dukungan decoder media tetap bergantung pada Android dan codec yang tersedia pada perangkat.

## Pemrosesan gambar, PDF scan, audio, dan video

- Gambar didekode langsung dari stream dan menggunakan downsampling sebelum OCR; resolusi gambar asli dan ukuran file tetap dicatat jika metadata ukuran tersedia.
- OCR gambar memakai ML Kit Text Recognition on-device dengan batas sisi hasil decode sekitar 2048 piksel untuk mengendalikan RAM.
- PDF dengan lapisan teks diproses terlebih dahulu. Jika lapisan teks kosong, halaman dirender satu per satu dan diproses dengan OCR lokal hingga maksimal 50 halaman.
- PDF scan yang lebih panjang akan diberi peringatan bahwa halaman di atas batas OCR tidak diproses. PDF kompleks atau berukuran besar masih dibatasi memori yang diperlukan PDFBox.
- Video dibaca melalui URI tanpa menyalin seluruh file ke RAM. OCR memakai hingga tiga cuplikan skala kecil pada titik waktu yang tersebar dan menggunakan satu recognizer untuk seluruh cuplikan. Pada Android API 26, OCR frame dilewati agar tidak memuat frame penuh ke RAM.
- Audio dibaca melalui decoder Android untuk mengekstrak metadata seperti durasi, judul, artis, album, genre, bitrate, dan jumlah track jika tersedia.
- Signature AAC ADTS, frame MPEG audio, dan Opus pada Ogg dibedakan lebih baik. Dukungan codec tetap bergantung pada decoder Android perangkat.
- Transkripsi ucapan/lirik audio belum tersedia. OCR video membaca teks yang terlihat pada cuplikan, bukan dialog atau subtitle lengkap.

## Perbaikan stabilitas dan penggunaan memori pada 1.6.0

- Isi Markdown tiap hasil disimpan sebagai cache sementara. Daftar hasil menyimpan metadata dan lokasi cache agar seluruh dokumen tidak terus berada di RAM.
- Memulai batch baru tidak menghapus hasil terdahulu. Hasil dapat dibersihkan dengan tombol **Hapus hasil**.
- Antrean dan status batch dikelola oleh `ViewModel`, sehingga pergantian orientasi layar tidak menghilangkan hasil yang sudah selesai.
- Status proses menampilkan jumlah file yang telah selesai dan menyediakan tombol pembatalan. Pembatalan dilakukan pada batas aman antarfile; operasi parser yang sedang berjalan tidak selalu dapat dihentikan seketika.
- Penggabungan Markdown hanya dihitung ketika diminta, bukan setiap kali daftar hasil berubah.
- Pemindaian ZIP membatasi jumlah entri, ukuran entri, dan total data dekompresi termasuk entri yang dilewati.
- CSV mencoba mendeteksi pemisah koma, titik koma, tab, dan pipe. JSON/JSONL kini menerima nilai primitif seperti string, angka, boolean, dan null.
- Signature AAC ADTS, frame MPEG audio, dan Opus di dalam Ogg dibedakan lebih baik.

## Batasan yang diketahui

- PDF berbasis teks diproses seperti biasa. PDF scan yang hanya berisi gambar kini menjalani OCR lokal hingga maksimal 50 halaman; halaman lebih lanjut tidak diproses dan akan diberi peringatan.
- DOC, XLS, dan PPT biner versi lama belum didukung.
- XLSX menampilkan nilai sel yang tersimpan; rumus tidak dihitung ulang. Format sel, grafik, dan tata letak spreadsheet tidak dipertahankan.
- PPTX mengekstrak teks per slide; gambar, animasi, catatan pembicara, dan layout tidak dipertahankan.
- ODT/ODP mengekstrak paragraf dan heading; tata letak dan media tertanam tidak dipertahankan. ODS diekstrak sebagai tabel.
- EPUB mengekstrak isi HTML/XHTML; urutan bab mengikuti urutan nama entri arsip dan dapat berbeda dari spine pada sebagian buku.
- DOCX mengambil paragraf dan heading dasar; tabel kompleks, gambar, catatan kaki, header/footer, dan tata letak belum dipertahankan.
- OCR bahasa/aksara tertentu, tulisan tangan, gambar buram, atau teks yang sangat kecil dapat keliru atau tidak terdeteksi.
- Audio dan video yang codec-nya tidak didukung decoder perangkat hanya menghasilkan laporan dasar dengan peringatan.
- Batas ukuran file dokumen/arsip yang dibaca ke buffer adalah 64 MB. Pembaca arsip membatasi konten teks terpilih hingga 40 MB, entri terpilih hingga 12 MB, entri lain hingga 32 MB, dan total hasil dekompresi arsip hingga 80 MB. DOCX dan pendeteksian jenis arsip memiliki batas dekompresi tersendiri. Gambar diproses dengan stream; audio/video menggunakan URI/metadata tanpa menyalin seluruh media ke RAM.
- Hasil konversi disimpan di direktori cache aplikasi. Android dapat menghapus cache ketika ruang penyimpanan rendah; ekspor otomatis ke folder keluaran merupakan pilihan paling aman untuk hasil penting.
- Selalu tinjau hasil Markdown sebelum digunakan lebih lanjut. Konversi tidak menjamin format identik dengan tampilan dokumen asli.

## Privasi dan penyimpanan

Pemrosesan dilakukan secara lokal. File asli tidak diubah dan tidak diunggah ke server. Folder keluaran disimpan sebagai URI Storage Access Framework dengan izin yang diberikan Android; jika izin dicabut, pengguna perlu memilih folder kembali.

## Build

- Platform: Android native, Kotlin, Jetpack Compose
- Minimum SDK: 26
- Target SDK: 35
- JDK: 17
- Gradle: 8.9
- Build debug: `gradle --no-daemon :app:assembleDebug`
- Build release: `gradle --no-daemon :app:assembleRelease` (menghasilkan APK release unsigned; penandatanganan distribusi memerlukan konfigurasi keystore)
- Tes unit: `gradle --no-daemon :app:testDebugUnitTest`
- Android lint: `gradle --no-daemon :app:lintDebug`

GitHub Actions menjalankan tes unit, lint, dan build release pada push ke `main` serta pull request menuju `main`, lalu mengunggah artefak `Marka-1.9.0-unsigned.apk`.
