# VietPhrase Browser

Trình duyệt & ứng dụng **đọc Việt–Trung song ngữ hỗ trợ học tiếng Trung** — **mã nguồn mở, hoàn toàn offline** cho Android.

Mở trực tiếp trang web tiếng Trung (bách khoa, bài viết, tài liệu, văn bản đọc hiểu), đối chiếu **Hán tự gốc ↔ nghĩa tiếng Việt** ngay trên từng đoạn, tra tách từ tại chỗ, lưu sổ tay từ vựng cá nhân và nghe đọc nền. Lõi dịch **C++ NDK (`mmap` + Double-Array Trie + Viterbi DP)** chạy dưới `5 ms`, đi kèm tuỳ chọn **AI dịch ngữ cảnh ngay trên điện thoại (`llama.cpp` + GGUF)** — không cần server, không cần VPN, không tốn phí API.

> **[Tải file APK mới nhất tại mục Releases](https://github.com/tessal-hub/vietphrase-browser/releases)** *(hiện hỗ trợ `arm64-v8a`, Android 8.0+).*

---

## Ảnh chụp màn hình

| Trang chủ sạch | Đọc song ngữ + Pinyin | Tách từ, Pinyin & sổ tay | Nền giấy & TTS |
| :---: | :---: | :---: | :---: |
| ![Trang chủ](docs/screenshots/home.png) | ![Đọc song ngữ kèm Pinyin](docs/screenshots/reader_bilingual.png) | ![Tách từ & lưu từ vựng kèm Pinyin](docs/screenshots/vocab_lookup.png) | ![Tuỳ chỉnh hiển thị](docs/screenshots/reader_settings.png) |

---

## Tính năng hỗ trợ học tiếng Trung

- **Đọc song ngữ Trung–Việt từng đoạn (`Song ngữ`) & Pinyin offline (`Pinyin`):**
  - Bật/tắt **`Song ngữ`** để đối chiếu chữ Hán gốc ngay trên bản dịch tiếng Việt trong Chế độ Đọc tập trung.
  - Bật/tắt **`Pinyin`** (từ thanh dưới hoặc trong menu **`Aa`**) để hiện phiên âm **Pinyin có thanh điệu** (`ā á ǎ à`) bằng Android ICU `Transliterator("Han-Latin")` ngay trên thiết bị (Android 10+, không làm phình dung lượng APK, hỗ trợ cả Giản thể và Phồn thể). Khi bật cùng `Song ngữ`, ứng dụng hiển thị 3 tầng học tập: **Pinyin → Chữ Hán → Tiếng Việt**.
- **Tách từ, Hán–Việt & Sổ tay từ vựng / Sentence Mining 1 chạm (Anki):**
  - Nhấn giữ bất kỳ đoạn văn nào (hoặc bôi đen trực tiếp trên web) để mở hộp **Thêm Name / Sửa từ** với các chip ánh xạ **Trung ↔ Việt**, **Pinyin có thanh điệu** và **Hán–Việt từng chữ** (lõi C++ `nativeToHanViet` hỗ trợ cả Phồn thể → Giản thể → Hán–Việt).
  - Bấm **`+ Lưu thẻ Anki (từ + câu gốc + nghĩa)`** để đẩy thẳng thẻ sang **AnkiDroid** (qua ContentProvider API) hoặc tự động lưu vào tệp `vietphrase_cards.tsv` tương thích Anki Desktop/Mobile.
  - **Auto-NER gợi ý Name 1 chạm:** tự phát hiện tên môn phái, địa danh, cảnh giới, bảo vật, danh hiệu trong chương đang đọc để duyệt nhanh vào `Names` riêng của truyện (`Tủ → Names` hoặc menu `Aa`).
  - Lưu nghĩa riêng theo từng đầu sách/chủ đề hoặc áp dụng cho **Mọi trang**; hỗ trợ nhập/xuất `Names.txt` và sao lưu toàn bộ dữ liệu bằng 1 file `.json`.
- **Tự động chuyển Phồn thể → Giản thể (`T2S`):**
  - Lõi C++ tích hợp sẵn bảng **`T2S` (2.965 ký tự)** giúp người học đọc hiểu mượt cả tài liệu **Giản thể** (Đại lục) lẫn **Phồn thể** (Đài Loan) — đồng thời tự chuẩn hoá trước khi khớp từ điển & AI.
- **Lõi tra từ & dịch cấu trúc VietPhrase 2.2 (C++ NDK):**
  - Tách riêng gói từ điển **`full_pack.zip` (8.1 MB · 628.665 mục VietPhrase, 186.584 Names, 17.053 âm Hán–Việt, 39 Luật Nhân)** sang tải theo nhu cầu từ GitHub Releases (`dict-pack-v5`), giúp APK Release R8 **chỉ còn `~7 MB`**! Bộ từ điển cơ bản tích hợp sẵn chạy ngay tức thì; trong **`Tủ → Từ điển`** bấm **1 chạm tải bộ FULL** (hoặc import bộ QuickTranslator `.zip`/`.txt` ngoài).
  - Sau khi biên dịch sang **`mmap`**, khởi động `~10 ms`, dịch `3.000` chữ trong **`~3.5–4.5 ms`**, tiết kiệm RAM.
  - Phân đoạn **Viterbi DP**, đảo cấu trúc câu hiện đại (`的时候 → khi`, `的`, `比...更加...`, `最+Adj`, `却` theo ngữ cảnh), hỗ trợ import bộ từ điển QuickTranslator `.zip` / `.txt` (UTF-8 / UTF-16LE).
- **AI dịch ngữ cảnh Offline (`llama.cpp` GGUF — tuỳ chọn):**
  - Chạy hoàn toàn trên điện thoại (`libvp_llama.so` nạp lười khi bạn bấm `Dịch AI`) để giải thích mượt các câu khó/văn viết mà dịch máy thô chưa tự nhiên.
  - Hỗ trợ ARMv8.2-A DotProd + FP16, Flash Attention, KV cache `Q8_0`, tái dùng KV prefix, lưu cache SQLite 200 bài.
  - Danh mục ưu tiên **2 model chính chủ**:
    - **`HY-MT1.5-1.8B (Q4_K_M)`** — từ [`tencent/HY-MT1.5-1.8B-GGUF`](https://huggingface.co/tencent/HY-MT1.5-1.8B-GGUF) *(khuyên dùng: chuyên dịch Trung–Việt, sạch chữ Hán, ~950 MB–1.5 GB RAM)*.
    - **`Qwen2.5-3B-Instruct (Q4_K_M)`** — từ [`Qwen/Qwen2.5-3B-Instruct-GGUF`](https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF) *(cho máy RAM 8 GB+)*.
  - Cũng hỗ trợ **Gemini** và **OpenAI-compatible API** nếu muốn dùng online.
- **Luyện nghe thụ động & Trải nghiệm đọc tập trung:**
  - Đọc giọng nói chạy nền (`MediaPlayback` + **`MediaSession` điều khiển tai nghe Bluetooth** + hẹn giờ tắt `15 / 30 / 60` phút + **từ điển sửa phát âm TTS** cho tên riêng/từ viết tắt).
  - **Thermal Guard tự động giảm nhiệt** (`PowerManager.currentThermalStatus`) tự nghỉ ngắn khi máy ấm/nóng lúc dịch AI offline.
  - **Đồng bộ WebDAV** (`Nextcloud / OwnCloud / Koofr / NAS`) lưu/khôi phục `Names`, dấu trang và tiến độ đọc trong **`Tủ → Tủ truyện`**.
  - 4 màu nền giấy đạt chuẩn **WCAG 2.1 AA** (`Sáng`, `Sepia`, `Tối`, `AMOLED`), giới hạn độ rộng dòng `640dp`, lật trang bằng phím âm lượng.
  - Tích hợp **AdBlock cosmetic CSS** (`adblock_cosmetic.css` chặn banner chen giữa, popup, nút tải app giả), **Site Rules JSON động** (`site_rules.json` cho phép nạp rule tùy chỉnh không cần cài lại APK), bẻ khoá chống copy (`user-select: none`), lọc dòng quảng cáo rác (`记住网址`, `本章未完`, URL thừa...), tải trước trang sau, và đa tab (1–5 tab).
- **Tải offline hàng loạt & Xuất sách `.EPUB` / `.TXT`:**
  - Trong **Tủ → Tủ truyện**, tải liên tiếp **10 / 25 / 50 chương** lưu cục bộ và xuất thẳng ra **EPUB 3** hoặc **UTF-8 TXT** (hỗ trợ cả bản đơn ngữ Việt lẫn **song ngữ Trung–Việt** cho Moon+ Reader, KOReader, Kindle, Calibre).
- **Cập nhật OTA qua GitHub Releases:**
  - App tự kiểm tra bản mới (tối đa 1 lần/ngày, im lặng nếu không có) hoặc kiểm tra thủ công tại **`Tủ → Từ điển → Cập nhật ứng dụng (OTA)`**.
  - Tự chọn đúng APK **Lite** hoặc **Full** theo bản đang cài, tải kèm tiến độ, xác minh **SHA-256** (lấy từ GitHub API) và mở trình cài đặt Android (xin quyền "Cài đặt ứng dụng không rõ nguồn gốc" nếu chưa bật).
- **APK gọn nhẹ (R8 shrinking) & Kiểm thử tự động (CI):**
  - Bản Release bật **R8 + resource shrinking** kèm tách `full_pack.zip` tải on-demand → dung lượng APK giảm từ **`25.1 MB` → `~7 MB`**!
  - Kèm **C++ host regression tests (CTest)**, **22 JVM unit tests (JUnit)** và **GitHub Actions CI** (`.github/workflows/android-ci.yml`).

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

1. Tải **1 trong 2 bản APK** từ trang **[Releases](https://github.com/tessal-hub/vietphrase-browser/releases)** (`arm64-v8a`, Android 8.0+; Pinyin offline cần Android 10+):
   - **`Lite` (`~7.4 MB`)**: siêu nhẹ, có sẵn từ điển cơ bản; tải bộ FULL `8.1 MB` trong **Tủ → Từ điển** khi cần.
   - **`Full` (`~15.1 MB`)**: đóng gói sẵn **628.665 mục VietPhrase + 186.584 Names + 17.053 âm Hán–Việt + 39 Luật Nhân**, cài xong dùng offline 100% không cần tải thêm.
2. *(Tuỳ chọn — AI dịch ngữ cảnh)* Xem hướng dẫn kết nối model offline hoặc online ngay bên dưới.

---

## Hướng dẫn kết nối Model AI (Offline & Online)

VietPhrase Browser mặc định dịch tức thì bằng lõi **C++ VietPhrase 2.2** (< 5 ms, không cần AI). Khi gặp câu khó hoặc muốn đọc mượt theo ngữ cảnh, bạn có thể nối thêm **1 trong 3 cách** dưới đây (cũng có bản tóm tắt trực tiếp trong app tại **`Tủ → Từ điển → Hướng dẫn nối model AI`**):

### Cách 1: Model Offline `.gguf` chạy ngay trên điện thoại (Miễn phí 100%, không cần mạng)

**1a. Tải trực tiếp trong ứng dụng:**
1. Mở app → chạm nút **Tủ** → chuyển sang tab **Từ điển**.
2. Kéo xuống mục **Làm mượt AI** → chọn chế độ **Offline (GGUF)**.
3. Chọn văn phong phù hợp → bấm **Tải model** ở **`HY-MT1.5-1.8B (Q4_K_M)`** (~1.08 GB, chính chủ Tencent).
4. Đợi tải xong → vào Chế độ Đọc → bấm nút **`Dịch AI`** ở góc trên bên phải.

**1b. Tự tải file `.gguf` bằng PC / trình duyệt rồi nạp vào app:**
1. Tải file `.gguf` (định dạng `Q4_K_M` hoặc `Q4_0`) từ nguồn chính chủ trên Hugging Face:
   - [`tencent/HY-MT1.5-1.8B-GGUF`](https://huggingface.co/tencent/HY-MT1.5-1.8B-GGUF) *(khuyên dùng: chuyên dịch Trung–Việt, sạch chữ Hán)*.
   - [`Qwen/Qwen2.5-3B-Instruct-GGUF`](https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF) *(cho máy RAM 8 GB+)*.
   - Hoặc bất kỳ model `.gguf` nào khác hỗ trợ kiến trúc `llama.cpp`.
2. Chép file `.gguf` vào thư mục **`Downloads`** trên điện thoại.
3. Trong app: **Tủ → Từ điển → Offline (GGUF) → `Chọn file .gguf có sẵn trên máy`**, chọn file vừa chép.
4. Chọn **Số luồng CPU** (`4` là cân bằng tốt cho đa số máy tầm trung; có thể thử `6` nếu máy mạnh).
5. Khi đọc xong và muốn trả lại bộ nhớ cho hệ thống, bấm **`Giải phóng RAM`**.

| RAM thiết bị | Model khuyến nghị | Ghi chú |
|---|---|---|
| **6 GB RAM** | `HY-MT1.5-1.8B Q4_K_M` (~1.08 GB) | Chạy mượt nhất (~950 MB–1.5 GB RSS), chuyên dịch Trung–Việt |
| **8 GB+ RAM** | `Qwen2.5-3B-Instruct Q4_K_M` (~1.9 GB) | Hiểu ngữ cảnh rộng hơn, tốn thêm RAM và thời gian xử lý |

> **Mẹo nhỏ:** Bật **`Tự dịch ngầm chương sau`** để app dịch sẵn khi bạn cuộn ≥ 65% trang, tránh phải chờ lúc lật trang.

### Cách 2: Kết nối Google Gemini API (Online, nhanh, có hạn mức miễn phí)

1. Truy cập [Google AI Studio API Keys](https://aistudio.google.com/apikey) → đăng nhập tài khoản Google → bấm **Create API key**.
2. Trong app: **Tủ → Từ điển → Làm mượt AI** → chọn **`Gemini`**.
3. Dán API Key vào ô **API Key**, kiểm tra ô **Model** (ví dụ `gemini-2.5-flash-lite` hoặc `gemini-2.5-flash`).
4. Bấm **`Lưu cấu hình AI`**.
5. Vào Chế độ Đọc → bấm **`Dịch AI`**.

### Cách 3: Kết nối OpenAI / DeepSeek / Groq / Ollama & LM Studio trên PC (OpenAI-compatible)

1. Trong app: **Tủ → Từ điển → Làm mượt AI** → chọn **`OpenAI API`**.
2. Điền **Base URL**, **Model**, **API Key** theo bảng cấu hình mẫu dưới đây → bấm **`Lưu cấu hình AI`**:

| Dịch vụ | Base URL | Model gợi ý | API Key |
|---|---|---|---|
| **OpenAI** | `https://api.openai.com/v1` | `gpt-4o-mini` | Key `sk-...` từ platform.openai.com |
| **DeepSeek** | `https://api.deepseek.com/v1` | `deepseek-chat` | Key từ platform.deepseek.com |
| **Groq** *(rất nhanh)* | `https://api.groq.com/openai/v1` | `llama-3.3-70b-versatile` | Key `gsk_...` từ console.groq.com |
| **Ollama (PC cùng Wi-Fi)** | `http://<IP-PC>:11434/v1` | `qwen2.5:7b` *(hoặc model đã pull)* | Điền bất kỳ, vd: `ollama` |
| **LM Studio (PC cùng Wi-Fi)** | `http://<IP-PC>:1234/v1` | Tên model đang nạp trong LM Studio | Điền bất kỳ, vd: `lm-studio` |

> **Lưu ý khi dùng Ollama / LM Studio qua Wi-Fi nội bộ:**
> - **Ollama:** khởi chạy với biến môi trường `OLLAMA_HOST=0.0.0.0 ollama serve` (và mở cổng `11434` trên Windows Firewall nếu cần).
> - **LM Studio:** vào tab *Local Server* → bật **Serve on Local Network** (cổng mặc định `1234`).
> - Lấy IP LAN của PC (trên Windows: `ipconfig` → xem dòng *IPv4 Address*, vd `192.168.1.10`) để thay vào `<IP-PC>`.
> - **Bảo mật:** API Key chỉ lưu cục bộ trong `SharedPreferences` trên điện thoại, ứng dụng không gửi key đi bất kỳ máy chủ trung gian nào khác ngoài endpoint bạn tự cấu hình.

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

## Phát hành bản cập nhật OTA (GitHub Releases)

App đọc `https://api.github.com/repos/tessal-hub/vietphrase-browser/releases?per_page=20`, bỏ qua release `draft`/`prerelease` và tag không phải dạng `vX.Y.Z` (nên release `dict-pack-*` không ảnh hưởng). Với bản mới hơn `versionName` đang cài, app tải asset `.apk` có `-full-` trong tên nếu đang dùng bản **Full**, ngược lại chọn bản **Lite**.

Checklist mỗi lần phát hành:
1. Tăng `versionCode` (+1) và `versionName` trong `app/build.gradle.kts`.
2. Ký bằng **cùng một keystore** với bản người dùng đang cài (Android chỉ cho cài đè khi cùng chữ ký; nếu đổi keystore, người dùng phải gỡ rồi cài lại). Tạo keystore 1 lần bằng `keytool` (xem `keystore.properties.example`), giữ file `.keystore` + `keystore.properties` ở nơi an toàn (cả hai đều đã gitignore). Khai báo 4 GitHub Secrets `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD` để workflow `.github/workflows/release.yml` ký tự động khi push tag `v*.*.*`; thiếu secrets workflow sẽ rơi xuống ký debug kèm cảnh báo.
3. Cách dễ nhất: push tag `vX.Y.Z` (không *prerelease*) — workflow tự build 2 flavor, đổi tên APK (`VietPhrase-Browser-vX.Y.Z-arm64-v8a.apk` và `...-full-arm64-v8a.apk`), sinh `SHA256SUMS.txt` và tạo GitHub Release. Làm tay thì giữ nguyên quy ước tên file này.
4. Không đổi `applicationId` và không đổi tên asset pattern nếu không cập nhật lại logic trong `UpdateManager.kt`.

**Cập nhật Site Rules không cần APK mới:** tạo một GitHub Release riêng với tag `site-rules-vN` (đang dùng `site-rules-v1`), đính kèm `site_rules.json` và `site_rules.sha256` (nội dung là 1 dòng hex SHA-256 của file json). App kiểm tra bản này cùng nhịp kiểm tra OTA hằng ngày, hoặc thủ công tại **Tủ → Từ điển → Tải Site Rules mới nhất**. Muốn phát hành đợt rules mới: tạo tag `site-rules-v(N+1)` và cập nhật `REMOTE_RULES_VERSION` + 2 URL trong `SiteRulesUpdater` (`SiteRuleRegistry.kt`).

---

## Bảo mật file model `.gguf`

- File `.gguf` chỉ chứa **trọng số số học thuần túy** (không chứa mã thực thi Python/pickle như `.pt`/`.pkl`).
- Lõi chạy model (`libvp_llama.so`) được biên dịch trực tiếp từ mã nguồn công khai [`ggml-org/llama.cpp`](https://github.com/ggml-org/llama.cpp).
- Trọng số model **không nhúng trong APK** — người dùng chủ động tải từ nguồn chính chủ trên Hugging Face hoặc nhập file `.gguf` nội bộ.

---

## Đóng góp (Contributing)

Dự án hướng đến cộng đồng **học tiếng Trung tại Việt Nam**. Rất hoan nghênh PR và Issue:
- Cải thiện chất lượng dịch cụm từ, thành ngữ, quy tắc `LuatNhan`, và chuyển đổi `T2S`.
- Đề xuất tính năng hỗ trợ học tập (âm Hán–Việt từng chữ khi chạm từ, flashcard / Anki export, tra bộ thủ...).
- Cải thiện bộ lọc rác web, giao diện đọc song ngữ, và hiệu năng TTS / `llama.cpp`.

---

## Giấy phép

Phát hành theo giấy phép **MIT** — xem chi tiết tại [LICENSE](LICENSE).
*(Bộ từ điển mẫu đóng gói trong `assets/dict/` được tổng hợp từ dữ liệu cộng đồng QuickTranslator / OpenCC phục vụ mục đích học tập và đọc hiểu cá nhân.)*
