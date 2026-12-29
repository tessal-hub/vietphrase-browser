# VietPhrase Browser

Trình duyệt & ứng dụng **đọc Việt–Trung song ngữ hỗ trợ học tiếng Trung** — **mã nguồn mở, hoàn toàn offline** cho Android.

Mở trực tiếp trang web tiếng Trung (bách khoa, bài viết, tài liệu, văn bản đọc hiểu), đối chiếu **Hán tự gốc ↔ nghĩa tiếng Việt** ngay trên từng đoạn, tra tách từ tại chỗ, lưu sổ tay từ vựng cá nhân và nghe đọc nền. Lõi dịch **C++ NDK (`mmap` + Double-Array Trie + Viterbi DP)** chạy dưới `5 ms`, đi kèm tuỳ chọn **AI dịch ngữ cảnh ngay trên điện thoại (`llama.cpp` + GGUF)** — không cần server, không cần VPN, không tốn phí API.

> **[Tải file APK mới nhất tại mục Releases](https://github.com/tessal-hub/vietphrase-browser/releases)** *(hiện hỗ trợ `arm64-v8a`, Android 8.0+).*

---

## Ảnh chụp màn hình

| Trang chủ sạch | Đọc song ngữ Trung–Việt | Tách từ & sổ tay từ vựng | Nền giấy & TTS |
| :---: | :---: | :---: | :---: |
| ![Trang chủ](docs/screenshots/home.png) | ![Đọc song ngữ](docs/screenshots/reader_bilingual.png) | ![Tách từ & lưu từ vựng](docs/screenshots/vocab_lookup.png) | ![Tuỳ chỉnh hiển thị](docs/screenshots/reader_settings.png) |

---

## Tính năng hỗ trợ học tiếng Trung

- **Đọc song ngữ Trung–Việt từng đoạn (`Song ngữ`):**
  - Hiển thị trực tiếp dòng chữ Hán gốc ngay phía trên bản dịch tiếng Việt trong Chế độ Đọc tập trung, giúp luyện mắt, nhận diện chữ Hán và nắm cấu trúc câu trong ngữ cảnh thật.
- **Tách từ & Sổ tay từ vựng / thuật ngữ cá nhân:**
  - Nhấn giữ bất kỳ đoạn văn nào (hoặc bôi đen trực tiếp trên web) để mở hộp **Thêm Name / Sửa từ** với các chip ánh xạ **Trung ↔ Việt** từng cụm từ.
  - Lưu nghĩa riêng theo từng đầu sách/chủ đề hoặc áp dụng cho **Mọi trang**; hỗ trợ nhập/xuất `Names.txt` và sao lưu toàn bộ dữ liệu bằng 1 file `.json`.
- **Tự động chuyển Phồn thể → Giản thể (`T2S`):**
  - Lõi C++ tích hợp sẵn bảng **`T2S` (2.965 ký tự)** giúp người học đọc hiểu mượt cả tài liệu **Giản thể** (Đại lục) lẫn **Phồn thể** (Đài Loan) — đồng thời tự chuẩn hoá trước khi khớp từ điển & AI.
- **Lõi tra từ & dịch cấu trúc VietPhrase 2.2 (C++ NDK):**
  - Đóng gói sẵn bộ từ điển **FULL 628.665 mục VietPhrase**, **186.584 Names**, **17.053 âm Hán–Việt**, **39 Luật Nhân** qua **`mmap`** — khởi động `~10 ms`, dịch `3.000` chữ trong **`~4.5 ms`**, tiết kiệm RAM.
  - Phân đoạn **Viterbi DP**, đảo cấu trúc câu hiện đại (`的时候 → khi`, `的`, `比...更加...`, `最+Adj`, `却` theo ngữ cảnh), hỗ trợ import bộ từ điển QuickTranslator `.zip` / `.txt` (UTF-8 / UTF-16LE).
- **AI dịch ngữ cảnh Offline (`llama.cpp` GGUF — tuỳ chọn):**
  - Chạy hoàn toàn trên điện thoại (`libvp_llama.so` nạp lười khi bạn bấm `Dịch AI`) để giải thích mượt các câu khó/văn viết mà dịch máy thô chưa tự nhiên.
  - Hỗ trợ ARMv8.2-A DotProd + FP16, Flash Attention, KV cache `Q8_0`, tái dùng KV prefix, lưu cache SQLite 200 bài.
  - Danh mục ưu tiên **2 model chính chủ**:
    - **`HY-MT1.5-1.8B (Q4_K_M)`** — từ [`tencent/HY-MT1.5-1.8B-GGUF`](https://huggingface.co/tencent/HY-MT1.5-1.8B-GGUF) *(khuyên dùng: chuyên dịch Trung–Việt, sạch chữ Hán, ~950 MB–1.5 GB RAM)*.
    - **`Qwen2.5-3B-Instruct (Q4_K_M)`** — từ [`Qwen/Qwen2.5-3B-Instruct-GGUF`](https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF) *(cho máy RAM 8 GB+)*.
  - Cũng hỗ trợ **Gemini** và **OpenAI-compatible API** nếu muốn dùng online.
- **Luyện nghe thụ động & Trải nghiệm đọc tập trung:**
  - Đọc giọng nói chạy nền (`MediaPlayback` + hẹn giờ tắt `15 / 30 / 60` phút + chỉnh tốc độ).
  - 4 màu nền giấy đạt chuẩn **WCAG 2.1 AA** (`Sáng`, `Sepia`, `Tối`, `AMOLED`), giới hạn độ rộng dòng `640dp`, lật trang bằng phím âm lượng.
  - Tích hợp **AdBlock**, bẻ khoá chống copy (`user-select: none`), lọc dòng quảng cáo rác (`记住网址`, `本章未完`, URL thừa...), tải trước trang sau, và đa tab (1–5 tab).

---

## Kiến trúc tổng thể

```text
Trang web tiếng Trung (Bách khoa / Tài liệu / Văn bản Giản & Phồn thể)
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
        └──▶ Reader Mode (Song ngữ Trung–Việt + Lọc rác + TTS nền)
                ├──▶ Nhấn giữ đoạn → Tách từ & Lưu sổ tay từ vựng
                └──▶ LocalAiPolisher (tuỳ chọn · libvp_llama.so · GGUF)
```

---

## Nguồn luyện đọc tích hợp sẵn

Trang chủ chia gọn thành 3 nhóm nguồn văn bản tiếng Trung để người học dễ lựa chọn:

| Nhóm | Nguồn | Đặc điểm |
|---|---|---|
| **Đài Loan (sạch)** *(mặc định)* | `Czbooks`, `Twkan`, `Sto` | Chữ Phồn thể, server ổn định, rất ít popup; app tự chuyển **Phồn → Giản** cho từ điển & AI |
| **Giản thể** | `69Shuba`, `Piaotia`, `Uukanshu`, `23us`, `Xbanxia`, `Shuhaige` | HTML gọn nhẹ, dễ bóc sang chế độ đọc song ngữ |
| **Chính chủ / Khác** | `Qidian`, `QQ Reading`, `Qimao`, `Rongshuxia` | Văn bản chuẩn sạch; kết hợp tốt cùng **Wikipedia tiếng Trung** (`zh.m.wikipedia.org`) |

> **Lưu ý kỹ thuật:** Một số trang web dùng kỹ thuật mã hoá font `.woff2` chống trích xuất (ví dụ `fanqienovel.com`) khiến `TreeWalker` không đọc được chữ Hán chuẩn. Bạn có thể dán tiêu đề văn bản vào ô tìm kiếm trên Trang chủ để tra nguồn text sạch tương ứng.

---

## Hiệu năng đo thực tế

Thiết bị thử nghiệm: **LG LM-Q920N** (Snapdragon 765G, 6 GB RAM, Android 16, `arm64-v8a`):

| Tác vụ | Kết quả |
|---|---|
| Nạp bộ từ điển FULL (`mmap`) | `~10 ms` (`~60 MB` file nhị phân) |
| Dịch văn bản `3.036` chữ (C++ VP 2.2) | **`4.5 ms`** |
| `VP2SelfTest` | **`15/15 PASS`** |
| `HY-MT1.5-1.8B Q4_K_M` (4 luồng CPU) | **`5.0–6.0 tok/s`**, `~6–13 s/đoạn`, nạp model `~6.5 s` |

---

## Cài đặt nhanh

1. Tải `VietPhrase-Browser-v2.2.0-arm64-v8a.apk` từ trang **[Releases](https://github.com/tessal-hub/vietphrase-browser/releases)** và cài lên điện thoại Android (`arm64-v8a`, Android 8.0+).
2. Lần mở đầu app tự nạp bộ từ điển offline tích hợp sẵn (~vài giây).
3. *(Tuỳ chọn — AI Offline)* Mở **Tủ → Từ điển → Offline (GGUF)**, tải **`HY-MT1.5-1.8B (Q4_K_M)`** chính chủ Tencent hoặc chọn file `.gguf` có sẵn trên máy.

---

## Hướng dẫn tự build từ mã nguồn

### Yêu cầu
- **JDK 21**
- **Android SDK** (`compileSdk = 36`, `minSdk = 26`, `targetSdk = 35`)
- **Android NDK `28.2.13676358`** & **CMake `3.31.6`**
- **Gradle 8.x / 9.x**

### 1. (Tuỳ chọn) Bật lõi AI Offline `llama.cpp`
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

- File `.gguf` chỉ chứa **trọng số số học thuần túy** (không chứa mã thực thi Python/pickle như `.pt`/`.pkl`).
- Lõi chạy model (`libvp_llama.so`) được biên dịch trực tiếp từ mã nguồn công khai [`ggml-org/llama.cpp`](https://github.com/ggml-org/llama.cpp).
- Trọng số model **không nhúng trong APK** — người dùng chủ động tải từ nguồn chính chủ trên Hugging Face hoặc nhập file `.gguf` nội bộ.

---

## Đóng góp (Contributing)

Dự án hướng đến cộng đồng **học tiếng Trung tại Việt Nam**. Rất hoan nghênh PR và Issue:
- Cải thiện chất lượng dịch cụm từ, thành ngữ, quy tắc `LuatNhan`, và chuyển đổi `T2S`.
- Đề xuất tính năng hỗ trợ học tập (Pinyin, âm Hán–Việt từng chữ khi chạm từ, flashcard / Anki export...).
- Cải thiện bộ lọc rác web, giao diện đọc song ngữ, và hiệu năng TTS / `llama.cpp`.

---

## Giấy phép

Phát hành theo giấy phép **MIT** — xem chi tiết tại [LICENSE](LICENSE).
*(Bộ từ điển mẫu đóng gói trong `assets/dict/` được tổng hợp từ dữ liệu cộng đồng QuickTranslator / OpenCC phục vụ mục đích học tập và đọc hiểu cá nhân.)*
