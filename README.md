# VietPhrase Browser

Trình duyệt & trình đọc tiểu thuyết Trung–Việt **mã nguồn mở, hoàn toàn offline** cho Android. Mở trực tiếp web truyện Trung, tự động dịch sang tiếng Việt ngay trên máy bằng lõi **C++ NDK (Double-Array Trie + `mmap` + Viterbi DP)** — và hỗ trợ tuỳ chọn **AI dịch mượt ngay trên điện thoại (`llama.cpp` + GGUF)**, không cần server, không cần VPN, không tốn phí API.

---

## Tính năng nổi bật

- **Mini Browser tích hợp Adblock & Multi-Tab (1–5 tab):**
  - Chặn quảng cáo/popup web truyện rác bằng `shouldInterceptRequest()`.
  - Tab mới mở ra **Trang chủ sạch** (ô tìm kiếm, **Đọc tiếp**, và 3 tab nguồn truyện gọn gàng).
  - Bẻ khoá chống copy (`user-select: none`) trên các web truyện khó tính.
- **Lõi VietPhrase 2.2 viết bằng C++ NDK:**
  - Nạp bộ từ điển **FULL 628.665 mục VietPhrase**, **186.584 Names**, **17.053 Hán–Việt**, **39 Luật Nhân**, **2.965 ký tự Phồn → Giản (`T2S`)** qua **`mmap`** — khởi động ~`10 ms`, dịch `3.000` chữ trong **`~4.5 ms`**, tốn ít RAM.
  - Phân đoạn **Viterbi DP**, đảo cấu trúc câu hiện đại (`的时候 → khi`, `的`, `比...更加...`, `最+Adj`, `却` theo ngữ cảnh), xử lý viết hoa giữa câu trên thẻ `<a>`, và hỗ trợ **tự động chuyển Phồn thể → Giản thể** cho nguồn Đài Loan.
  - **Sửa Name tại chỗ** theo từng truyện hoặc **Mọi truyện** (hỗ trợ bôi đen trên web hoặc nhấn giữ đoạn trong Reader Mode với chip tách từ tự động).
  - Import gói QuickTranslator `.zip` hoặc lẻ từng file `.txt` (tự nhận UTF-8 / UTF-16LE).
- **Chế độ Đọc tập trung (Reader Mode kiểu Kindle / Apple Books):**
  - 4 màu nền giấy đạt chuẩn **WCAG 2.1 AA** (`Sáng`, `Sepia`, `Tối`, `AMOLED`), tự đổi màu icon thanh trạng thái hệ thống.
  - Tự động lọc dòng quảng cáo rác (`记住网址`, `本章未完`, `69书吧`, `求月票`...) trước khi đọc & trước khi đưa vào AI.
  - Đọc song ngữ Trung–Việt, lật trang bằng phím âm lượng, **tải trước chương sau**, **đọc giọng nói nền (`MediaPlayback` + hẹn giờ tắt 15/30/60p)**.
- **Dịch AI Offline (`llama.cpp` GGUF — tuỳ chọn):**
  - Thư viện `libvp_llama.so` tách riêng và **nạp lười** (chỉ mở khi bạn bấm `Dịch AI`).
  - Hỗ trợ biên dịch ARMv8.2-A DotProd + FP16, Flash Attention, KV cache `Q8_0`, tái dùng KV prefix giữa các đoạn, lưu cache SQLite 200 chương.
  - Tự chạy **`T2S`** trước khi khớp bảng thuật ngữ **Tiên hiệp / Kiếm hiệp / Đô thị / Khoa huyễn**, nên nguồn Phồn thể Đài Loan vẫn ăn đầy đủ glossary & `StoryNames`.
  - Danh mục ưu tiên **2 model chính chủ**:
    - **`HY-MT1.5-1.8B (Q4_K_M)`** — từ [`tencent/HY-MT1.5-1.8B-GGUF`](https://huggingface.co/tencent/HY-MT1.5-1.8B-GGUF) *(khuyên dùng: chuyên dịch Trung–Việt, sạch chữ Hán, ~950 MB–1.5 GB RAM)*.
    - **`Qwen2.5-3B-Instruct (Q4_K_M)`** — từ [`Qwen/Qwen2.5-3B-Instruct-GGUF`](https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF) *(cho máy RAM 8 GB+)*.
  - Cũng hỗ trợ **Gemini** và **OpenAI-compatible API** nếu muốn dùng online.
- **Tủ truyện & Sao lưu:** lưu tiến độ đọc (`scrollY` / chế độ đọc), dấu trang, lịch sử và xuất/nhập toàn bộ dữ liệu bằng 1 file `.json`.

---

## Kiến trúc tổng thể

```text
Web Trung (Đài Loan / Giản thể / Chính chủ)
        │
        ▼
   WebView + AdBlock + JS TreeWalker (bóc text & MutationObserver)
        │  (batch async)
        ▼
   NativeVietPhraseEngine (C++ NDK · libvietphrase_engine.so)
     ├── T2SConverter (Phồn → Giản)
     ├── StoryNames + GlobalOverrides (DynamicTrie)
     ├── VietPhrase / Names / PhienAm (mmap Double-Array Trie)
     ├── ViterbiSegmenter + SyntaxRewriter + LuatNhanEngine
     └── PostProcessor
        │
        ├──▶ Ghi đè DOM trực tiếp (< 5 ms)
        └──▶ Reader Mode (Anti-junk filter + TTS nền)
                └──▶ LocalAiPolisher (tuỳ chọn · libvp_llama.so · GGUF)
```

---

## Nguồn truyện gợi ý tích hợp sẵn

Trang chủ chia 3 tab gọn gàng để giữ giao diện thoáng:

| Nhóm | Nguồn | Đặc điểm |
|---|---|---|
| **Đài Loan (sạch)** *(mặc định)* | `Czbooks` (`czbooks.net`), `Twkan` (`twkan.com`), `Sto` (`sto.cx`) | Server khỏe, rất ít popup; app tự chuyển **Phồn → Giản** cho cả VietPhrase lẫn AI |
| **Giản thể (STV)** | `69Shuba`, `Piaotia`, `Uukanshu`, `23us`, `Xbanxia`, `Shuhaige` | Nguồn tổng hợp phổ biến, HTML nhẹ, dễ bóc sang Reader Mode |
| **Chính chủ** | `Qidian`, `QQ Reading`, `Qimao` *(free dài kỳ)*, `Rongshuxia` | Text sạch chuẩn; Qidian/QQ khóa VIP sau ~50 chương |

> **Lưu ý về Fanqie (`fanqienovel.com`):** Web mã hóa font chữ `.woff2` chống crawl nên `TreeWalker` bóc text trực tiếp dễ ra ký tự rác. Cách tốt nhất là copy tên truyện gốc dán vào ô tìm kiếm trên Trang chủ rồi chọn nhanh chip **`Tìm free`**, **`site:czbooks`**, **`69Shuba`**, hoặc **`site:twkan`** để tìm bản text sạch còn domain sống.

---

## Hiệu năng đo thực tế

Thiết bị thử nghiệm: **LG LM-Q920N** (Snapdragon 765G, 6 GB RAM, Android 16, `arm64-v8a`):

| Tác vụ | Kết quả |
|---|---|
| Nạp bộ từ điển FULL (`mmap`) | `~10 ms` (`~60 MB` file nhị phân) |
| Dịch chương `3.036` chữ (C++ VP 2.2) | **`4.5 ms`** |
| `VP2SelfTest` | **`15/15 PASS`** |
| `HY-MT1.5-1.8B Q4_K_M` (4 luồng CPU) | **`5.0–6.0 tok/s`**, `~6–13 s/đoạn`, nạp model `~6.5 s` |

---

## Hướng dẫn tự build từ mã nguồn

### Yêu cầu
- **JDK 21**
- **Android SDK** (`compileSdk = 36`, `minSdk = 26`, `targetSdk = 35`)
- **Android NDK `28.2.13676358`** & **CMake `3.31.6`**
- **Gradle 8.x / 9.x**

### 1. (Tuỳ chọn) Bật lõi AI Offline `llama.cpp`
Nếu muốn build kèm `libvp_llama.so`, clone mã nguồn chính chủ `llama.cpp` vào thư mục `third_party`:

```bash
git clone --depth 1 https://github.com/ggml-org/llama.cpp.git app/src/main/cpp/third_party/llama.cpp
```

*(Nếu bỏ qua bước này, dự án vẫn build bình thường với lõi C++ VietPhrase 2.2 siêu nhẹ.)*

### 2. Build APK Debug
**Windows (PowerShell):**
```powershell
.\build.ps1 assembleDebug
```

**macOS / Linux:**
```bash
gradle assembleDebug
```

File APK xuất ra tại `app/build/outputs/apk/debug/app-debug.apk`.

---

## Bảo mật file model `.gguf`

- File `.gguf` là **dữ liệu trọng số thuần túy** (không chứa mã thực thi Python/pickle như `.pt`/`.pkl`).
- Toàn bộ mã nguồn C++ chạy model (`libvp_llama.so`) được biên dịch trực tiếp từ mã nguồn công khai [`ggml-org/llama.cpp`](https://github.com/ggml-org/llama.cpp).
- Trọng số model **không được nhúng vào APK** — bạn tự tải từ trang Hugging Face chính chủ hoặc chọn file `.gguf` có sẵn trên máy qua nút `Chọn file .gguf có sẵn trên máy`.

---

## Cấu trúc dự án

```text
vietphrase-browser/
├── PRODUCT.md          # Định hướng sản phẩm & accessibility
├── DESIGN.md           # Hệ thống thiết kế (VpTheme / ReaderTheme)
├── build.ps1           # Script build tự dò JDK / Android SDK / Gradle
└── app/src/main/
    ├── assets/
    │   ├── dict/       # full_pack.zip, ts_characters.txt, bộ mẫu
    │   └── js/         # vp_injector.js (TreeWalker, MutationObserver, chống copy)
    ├── cpp/            # Lõi VietPhrase 2.2 (DAT, mmap, Viterbi, LuatNhan, T2S) + llama_bridge.cpp
    └── java/com/vietphrase/browser/
        ├── browser/    # WebView bridge, Adblock, TabManager, Preloader, ReaderTextCleaner
        ├── data/       # SQLite WAL (Bookshelf, Names, Overrides, AI Cache 200 chương)
        ├── engine/     # NativeVietPhraseEngine, LocalLlamaEngine, LocalAiPolisher, ModelManager
        ├── service/    # TtsPlaybackService (MediaPlayback + Sleep Timer)
        └── ui/         # BrowserScreen, ReaderScreen, LibrarySheet, AddNameDialog, theme/
```

---

## Đóng góp (Contributing)

Rất hoan nghênh PR và Issue từ cộng đồng đọc truyện Việt Nam:
- Bổ sung từ/cụm từ hiện đại, quy tắc `LuatNhan`, sửa lỗi đảo ngữ câu.
- Báo lỗi bóc text trên các web truyện Trung cụ thể hoặc đề xuất domain mới còn sống.
- Cải thiện giao diện, TTS, hoặc tối ưu hiệu năng `llama.cpp` trên Android.

---

## Giấy phép

Phát hành theo giấy phép **MIT** — xem chi tiết tại [LICENSE](LICENSE).
*(Bộ từ điển mẫu đóng gói trong `assets/dict/` được tổng hợp từ dữ liệu cộng đồng QuickTranslator / OpenCC phục vụ mục đích học tập và đọc truyện cá nhân.)*
