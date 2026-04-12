# GUPPY Pipeline — Tự động cập nhật Android Deprecated API bằng LLM

Hệ thống tự động phát hiện và cập nhật các đoạn code Android sử dụng deprecated API sang API mới, đồng thời đảm bảo tương thích ngược (backward compatibility) giữa các phiên bản Android cũ và mới.

Dự án triển khai lại pipeline từ bài báo **"Automated Update of Android Deprecated API Usages with Large Language Models"** (GUPPY) bằng Kotlin, sử dụng Claude API thay vì GPT-4.

## Mục lục

- [Tổng quan](#tổng-quan)
- [Bắt đầu nhanh (Demo)](#bắt-đầu-nhanh-demo)
- [Kiến trúc Pipeline](#kiến-trúc-pipeline)
- [Cấu trúc thư mục](#cấu-trúc-thư-mục)
- [Yêu cầu hệ thống](#yêu-cầu-hệ-thống)
- [Cài đặt](#cài-đặt)
- [Hướng dẫn sử dụng](#hướng-dẫn-sử-dụng)
- [Chi tiết từng module](#chi-tiết-từng-module)
- [Cơ sở dữ liệu Deprecated API](#cơ-sở-dữ-liệu-deprecated-api)
- [Kiểm thử](#kiểm-thử)
- [Báo cáo kết quả](#báo-cáo-kết-quả)
- [Cơ sở lý thuyết](#cơ-sở-lý-thuyết)
- [Hạn chế](#hạn-chế)
- [Hướng phát triển](#hướng-phát-triển)

## Tổng quan

### Bài toán

Trong Android, API thay đổi liên tục qua các phiên bản. API cũ bị đánh dấu `@Deprecated` và dần bị thay thế hoặc loại bỏ. Nếu ứng dụng vẫn giữ code cũ, có thể gặp lỗi tương thích ở các phiên bản Android mới. Việc cập nhật deprecated API không đơn giản vì thường phải:

- Thay đổi nhiều dòng code, không chỉ đổi tên hàm
- Thêm kiểm tra `Build.VERSION.SDK_INT` để phân nhánh theo phiên bản
- Dùng cả API cũ và API mới trong cùng một đoạn code để tương thích hai phía

### Giải pháp

GUPPY Pipeline sử dụng LLM (Claude API) để:

1. **Phát hiện** các deprecated API usage trong mã nguồn
2. **Trích xuất** ngữ cảnh xung quanh (method, class, import)
3. **Sinh patch** thay thế deprecated API, giữ tương thích ngược bằng `Build.VERSION.SDK_INT` check
4. **Sinh test** Robolectric để kiểm tra hành vi trên cả API level cũ và mới
5. **Xác thực** bằng cách chạy test trên nhiều API level
6. **Tinh chỉnh lặp** (iterative refinement) — nếu test fail, phân tích lỗi và yêu cầu LLM sửa patch/test, lặp tối đa N vòng
7. **Áp dụng patch** vào file nguồn với khả năng backup/restore
8. **Xuất báo cáo** kết quả dưới dạng JSON và text

## Bắt đầu nhanh (Demo)

Chạy demo tương tác để xem toàn bộ pipeline hoạt động, **không cần API key**:

```bash
./gradlew run --args="demo"
```

Demo sẽ:
1. Quét thư mục mẫu `samples/android-app/` chứa code Android với deprecated API
2. Hiển thị từng bước: phát hiện → trích xuất → sinh patch → sinh test → validation → báo cáo
3. Sử dụng mock response (không gọi API thật) để minh họa luồng xử lý

Hoặc chỉ định thư mục nguồn riêng:

```bash
./gradlew run --args="demo ./your-android-src"
```

## Kiến trúc Pipeline

```
Input: Android source code (.kt / .java)
         │
         ▼
  [1] DeprecatedApiDetector
         │  Quét file, đối chiếu với deprecated API database
         ▼
  [2] ContextExtractor
         │  Trích xuất method body, class, imports
         ▼
  [3] PatchGenerator (Claude API)
         │  Sinh code mới với Build.VERSION.SDK_INT check
         ▼
  [4] TestGenerator (Claude API)
         │  Sinh Robolectric test cho old + new API level
         ▼
  [5] MultiApiValidator
         │  Chạy test trên nhiều API level
         ▼
     Pass? ──── Yes ────► [7] PatchApplier ──► [8] ReportGenerator
         │
         No
         ▼
  [6] FailureAnalyzer + IterativeRefiner
         │  Phân tích lỗi, refine patch/test, quay lại bước [5]
         │  (tối đa 5 vòng)
         ▼
     Pass? ──── Yes ────► [7] PatchApplier ──► [8] ReportGenerator
         │
         No ────► Báo cáo thất bại
```

## Cấu trúc thư mục

```
TTTN_project/
├── build.gradle.kts                          # Cấu hình Gradle (Kotlin DSL)
├── settings.gradle.kts
├── gradle.properties
├── gradlew / gradlew.bat                     # Gradle wrapper
│
├── src/
│   ├── main/
│   │   ├── kotlin/com/guppy/
│   │   │   ├── Main.kt                       # CLI entry point
│   │   │   ├── Demo.kt                       # Demo tương tác (không cần API key)
│   │   │   ├── Pipeline.kt                   # Orchestrator chính
│   │   │   │
│   │   │   ├── model/
│   │   │   │   └── Models.kt                 # Data classes dùng chung
│   │   │   │
│   │   │   ├── detector/
│   │   │   │   └── DeprecatedApiDetector.kt  # Phát hiện deprecated API
│   │   │   │
│   │   │   ├── extractor/
│   │   │   │   └── ContextExtractor.kt       # Trích xuất ngữ cảnh
│   │   │   │
│   │   │   ├── generator/
│   │   │   │   ├── PatchGenerator.kt         # Sinh patch qua Claude API
│   │   │   │   └── TestGenerator.kt          # Sinh test qua Claude API
│   │   │   │
│   │   │   ├── validation/
│   │   │   │   └── MultiApiValidator.kt      # Xác thực trên nhiều API level
│   │   │   │
│   │   │   ├── refinement/
│   │   │   │   ├── FailureAnalyzer.kt        # Phân tích nguyên nhân lỗi
│   │   │   │   └── IterativeRefiner.kt       # Vòng lặp tinh chỉnh
│   │   │   │
│   │   │   ├── applier/
│   │   │   │   └── PatchApplier.kt           # Áp dụng patch vào file
│   │   │   │
│   │   │   ├── report/
│   │   │   │   └── ReportGenerator.kt        # Xuất báo cáo JSON/text
│   │   │   │
│   │   │   └── llm/
│   │   │       └── ClaudeClient.kt           # HTTP client cho Claude API
│   │   │
│   │   └── resources/
│   │       └── deprecated_apis.json          # CSDL 15 deprecated APIs
│   │
│   └── test/
│       └── kotlin/com/guppy/                 # 130 unit + integration tests
│           ├── MainTest.kt
│           ├── PipelineTest.kt
│           ├── PipelineIntegrationTest.kt
│           ├── detector/DeprecatedApiDetectorTest.kt
│           ├── extractor/ContextExtractorTest.kt
│           ├── generator/PatchGeneratorTest.kt
│           ├── generator/TestGeneratorTest.kt
│           ├── validation/MultiApiValidatorTest.kt
│           ├── refinement/FailureAnalyzerTest.kt
│           ├── refinement/IterativeRefinerTest.kt
│           ├── applier/PatchApplierTest.kt
│           ├── report/ReportGeneratorTest.kt
│           └── llm/ClaudeClientTest.kt
│
└── samples/
    └── android-app/                          # Mã nguồn Android mẫu để test
        └── src/main/java/com/example/app/
            ├── MainActivity.kt               # 4 deprecated API usages
            └── DeviceHelper.kt               # 1 deprecated API usage
```

## Yêu cầu hệ thống

| Thành phần | Phiên bản |
|------------|-----------|
| JDK | 17+ |
| Gradle | 8.0+ (Gradle wrapper đi kèm) |
| Kotlin | 1.9.22 (cấu hình trong build.gradle.kts) |
| Android SDK | Có sẵn (để chạy validation thực tế) |

### Thư viện sử dụng

| Thư viện | Mục đích |
|----------|----------|
| `kotlinx-serialization-json` 1.6.2 | Parse/serialize JSON (deprecated API database, report) |
| `kotlinx-coroutines-core` 1.7.3 | Hỗ trợ xử lý bất đồng bộ |
| `okhttp` 4.12.0 | HTTP client gọi Claude API |
| `junit-jupiter` 5.10.1 | Framework kiểm thử |
| `mockk` 1.13.8 | Mock object cho unit test |
| `mockwebserver` 4.12.0 | Mock HTTP server cho test ClaudeClient |

## Cài đặt

### 1. Clone dự án

```bash
git clone <repository-url>
cd TTTN_project
```

### 2. Thiết lập API key

```bash
export ANTHROPIC_API_KEY="sk-ant-api03-..."
```

Hoặc truyền trực tiếp qua tham số `--api-key` khi chạy.

### 3. Build dự án

```bash
./gradlew build
```

### 4. Chạy test

```bash
./gradlew test
```

Kết quả mong đợi: **130 tests passed**.

### 5. Chạy demo (không cần API key)

```bash
./gradlew run --args="demo"
```

## Hướng dẫn sử dụng

### Chế độ Demo (không cần API key)

```bash
# Demo tương tác với mã nguồn mẫu
./gradlew run --args="demo"

# Demo với thư mục nguồn riêng
./gradlew run --args="demo ./your-android-src"
```

### Chế độ Pipeline đầy đủ (cần API key)

```bash
# Quét thư mục mã nguồn Android
./gradlew run --args="./samples/android-app/src/main/java --api-key YOUR_KEY"
```

### Tùy chọn đầy đủ

```bash
./gradlew run --args="<thư-mục-nguồn> [tùy-chọn]"
```

| Tùy chọn | Mô tả | Mặc định |
|----------|-------|----------|
| `--api-key <key>` | API key của Anthropic | Biến môi trường `ANTHROPIC_API_KEY` |
| `--model <model>` | Model Claude sử dụng | `claude-sonnet-4-20250514` |
| `--no-refine` | Tắt tinh chỉnh lặp (iterative refinement) | Bật |
| `--max-refine <n>` | Số vòng tinh chỉnh tối đa | 5 |
| `--auto-apply` | Tự động áp dụng patch vào file nguồn | Tắt |
| `--report-dir <dir>` | Thư mục lưu báo cáo JSON/text | Không lưu |
| `-h`, `--help` | Hiển thị hướng dẫn | - |

### Ví dụ sử dụng

```bash
# Chỉ quét và sinh patch (không áp dụng)
./gradlew run --args="./app/src/main/java --api-key sk-ant-..."

# Quét, sinh patch và tự động áp dụng vào file nguồn
./gradlew run --args="./app/src --api-key sk-ant-... --auto-apply"

# Xuất báo cáo ra thư mục output
./gradlew run --args="./app/src --api-key sk-ant-... --report-dir ./output"

# Dùng model mạnh hơn, tăng số vòng refine
./gradlew run --args="./app/src --api-key sk-ant-... --model claude-opus-4-20250514 --max-refine 10"

# Tắt iterative refinement (chỉ sinh patch 1 lần)
./gradlew run --args="./app/src --api-key sk-ant-... --no-refine"
```

## Chi tiết từng module

### 1. DeprecatedApiDetector

**File:** `detector/DeprecatedApiDetector.kt`

Quét các file `.kt` và `.java` trong thư mục nguồn, đối chiếu từng dòng với cơ sở dữ liệu deprecated API.

- Sử dụng regex pattern matching để nhận diện lời gọi deprecated API
- Bỏ qua các dòng comment (`//`, `/*`, `*`)
- Hỗ trợ quét đệ quy toàn bộ thư mục con
- Có thể tải CSDL deprecated API từ file JSON bên ngoài

**Đầu vào:** Thư mục chứa mã nguồn Android
**Đầu ra:** Danh sách `DeprecatedApiUsage` (file, dòng, API info)

### 2. ContextExtractor

**File:** `extractor/ContextExtractor.kt`

Trích xuất ngữ cảnh xung quanh một deprecated API usage để cung cấp cho LLM.

- Trích xuất thân method chứa lời gọi deprecated
- Trích xuất tên class và khai báo class
- Trích xuất danh sách import
- Sử dụng phân tích ngoặc nhọn `{}` để xác định phạm vi method/class

**Đầu vào:** `DeprecatedApiUsage`
**Đầu ra:** `ApiContext` (method body, class name, imports, class body, min/target SDK)

### 3. PatchGenerator

**File:** `generator/PatchGenerator.kt`

Gọi Claude API để sinh patch thay thế deprecated API.

**Prompt engineering:**
- System prompt yêu cầu: giữ tương thích ngược, dùng `Build.VERSION.SDK_INT` check, chỉ sửa tối thiểu
- User prompt bao gồm: deprecated API info, replacement API, API levels, method body, class context

**Đầu vào:** `ApiContext`
**Đầu ra:** `PatchResult` (original code, patched code, explanation, có version check không, có dùng replacement API không)

**Ví dụ patch sinh ra:**

```kotlin
// Trước (deprecated)
val color = resources.getColor(R.color.primary)

// Sau (patched — tương thích ngược)
val color = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
    ContextCompat.getColor(context, R.color.primary)
} else {
    @Suppress("DEPRECATION")
    resources.getColor(R.color.primary)
}
```

### 4. TestGenerator

**File:** `generator/TestGenerator.kt`

Gọi Claude API để sinh Robolectric test cho method đã được patch.

- Sinh test chạy trên API level trước deprecated (old)
- Sinh test chạy trên API level sau deprecated (new)
- Sử dụng `@Config(sdk = [level])` của Robolectric
- Đảm bảo test kiểm tra cả hai nhánh code (old API và new API)

**Đầu vào:** `ApiContext` + `PatchResult`
**Đầu ra:** `GeneratedTest` (test code, test class name, old/new API levels)

### 5. MultiApiValidator

**File:** `validation/MultiApiValidator.kt`

Chạy test đã sinh trên nhiều API level để xác thực patch.

- Tạo project Gradle tạm thời cho mỗi API level
- Inject `@Config(sdk = [level])` vào test code
- Chạy `gradle test` và parse kết quả
- Trả về pass/fail cho từng API level

**Đầu vào:** `GeneratedTest` + danh sách API levels
**Đầu ra:** Danh sách `ValidationResult` (api level, passed, error message)

### 6. FailureAnalyzer

**File:** `refinement/FailureAnalyzer.kt`

Phân tích nguyên nhân test fail để quyết định chiến lược sửa.

**Phân loại lỗi:**

| Loại lỗi | Mô tả | Hành động |
|----------|-------|-----------|
| `COMPILATION_ERROR` | Lỗi cú pháp, không compile được | Sửa cả patch và test |
| `TEST_ASSERTION_FAILURE` | Test assertion sai | Sửa test |
| `RUNTIME_EXCEPTION` | Exception khi chạy (NPE, ...) | Sửa patch |
| `MISSING_IMPORT` | Thiếu import | Sửa cả hai |
| `API_NOT_FOUND` | API không tồn tại trên API level đó | Sửa patch |
| `VERSION_CHECK_MISSING` | Thiếu kiểm tra SDK_INT | Sửa patch |

**Chiến lược quyết định:**
- Patch không có version check → `REFINE_PATCH`
- Chỉ có assertion failure → `REFINE_TEST`
- Compilation error → `REFINE_BOTH`
- API not found → `REFINE_PATCH`
- Fail chỉ trên old API → `REFINE_PATCH` (có thể đã phá vỡ tương thích ngược)

### 7. IterativeRefiner

**File:** `refinement/IterativeRefiner.kt`

Vòng lặp tinh chỉnh tự động theo mô hình GUPPY.

```
Vòng lặp (tối đa N lần):
  1. Phân tích lỗi (FailureAnalyzer)
  2. Quyết định sửa patch, test, hoặc cả hai
  3. Gọi Claude API để sinh phiên bản mới
  4. Chạy lại validation
  5. Nếu pass → dừng, trả về kết quả
  6. Nếu fail → quay lại bước 1
```

- Mặc định tối đa 5 vòng lặp (có thể cấu hình qua `--max-refine`)
- Mỗi vòng lặp gửi error context cho LLM để giúp sửa chính xác hơn
- Ghi lại lịch sử mỗi vòng lặp (action, analysis, kết quả)

### 8. PatchApplier

**File:** `applier/PatchApplier.kt`

Áp dụng patch vào file nguồn gốc.

- Tìm và thay thế đoạn code cũ bằng code mới
- Giữ nguyên indentation của file gốc
- Tự động tạo file backup (`.bak`) trước khi sửa
- Hỗ trợ restore từ backup
- Sử dụng whitespace-normalized matching khi exact match thất bại

### 9. ReportGenerator

**File:** `report/ReportGenerator.kt`

Xuất báo cáo kết quả pipeline.

**Định dạng hỗ trợ:**
- **JSON** (`report.json`): đầy đủ, có thể xử lý tự động
- **Text** (`report.txt`): đọc được trên console

**Nội dung báo cáo:**
- Tổng số usages đã xử lý
- Số lượng thành công / thất bại
- Tỉ lệ thành công (%)
- Chi tiết từng usage: file, dòng, API, trạng thái, version check, explanation, validation results

### 10. ClaudeClient

**File:** `llm/ClaudeClient.kt`

HTTP client giao tiếp với Anthropic Messages API.

- Sử dụng OkHttp cho HTTP requests
- Gửi system prompt + user message
- Parse response JSON, trích xuất text từ content blocks
- Timeout: connect 60s, read 120s
- Hỗ trợ cấu hình model và max_tokens
- Nhận `baseUrl` qua constructor (hỗ trợ testing với MockWebServer)

## Cơ sở dữ liệu Deprecated API

File `src/main/resources/deprecated_apis.json` chứa 15 deprecated API phổ biến:

| API | Deprecated từ | Thay thế bằng |
|-----|--------------|---------------|
| `Resources.getColor(int)` | API 23 | `ContextCompat.getColor()` |
| `Resources.getDrawable(int)` | API 22 | `ContextCompat.getDrawable()` |
| `View.setBackgroundDrawable()` | API 16 | `View.setBackground()` |
| `ConnectivityManager.getActiveNetworkInfo()` | API 29 | `getActiveNetwork() + NetworkCapabilities` |
| `TelephonyManager.getDeviceId()` | API 26 | `TelephonyManager.getImei()` |
| `Activity.startActivityForResult()` | API 31 | `ActivityResultLauncher.launch()` |
| `Activity.onActivityResult()` | API 31 | `ActivityResultCallback` |
| `AsyncTask.execute()` | API 30 | `Executor / Coroutines` |
| `Fragment.onAttach(Activity)` | API 28 | `Fragment.onAttach(Context)` |
| `Canvas.clipRegion()` | API 28 | `Canvas.clipPath() / clipRect()` |
| `PreferenceManager.getDefaultSharedPreferences()` | API 29 | `AndroidX PreferenceManager` |
| `NotificationManager.notify()` | API 26 | `NotificationChannel` |
| `AudioManager.setStreamVolume()` | — | `adjustStreamVolume()` |
| `ListView.setOnItemClickListener()` | — | `RecyclerView` |
| `Settings.Secure.getString(ANDROID_ID)` | — | `Per-app ID / AdvertisingId` |

Có thể mở rộng bằng cách thêm entry vào file JSON hoặc tải từ file bên ngoài.

## Kiểm thử

### Chạy toàn bộ test

```bash
./gradlew test
```

### Kết quả: 130 tests

| Module | Số test | Nội dung kiểm thử |
|--------|---------|-------------------|
| DeprecatedApiDetectorTest | 11 | Phát hiện API, bỏ qua comment, line number, quét thư mục |
| ContextExtractorTest | 10 | Trích xuất class/method/import, xử lý file không tồn tại |
| PatchGeneratorTest | 10 | Prompt building, parse response, phát hiện version check |
| TestGeneratorTest | 9 | Prompt building, parse test code, API level calculation |
| MultiApiValidatorTest | 11 | Inject API level, tạo project, parse kết quả, generate build file |
| FailureAnalyzerTest | 14 | Phân loại lỗi, quyết định action, build error summary |
| IterativeRefinerTest | 8 | Parse refinement, prompt building, max iterations |
| PatchApplierTest | 12 | Áp dụng patch, backup, restore, whitespace handling |
| ReportGeneratorTest | 12 | Tính toán, JSON output, text output, lưu file |
| ClaudeClientTest | 10 | HTTP request/response, headers, error handling (MockWebServer) |
| PipelineTest | 5 | Quét thư mục, xử lý empty, nhiều file |
| PipelineIntegrationTest | 6 | Chuỗi Detector→Extractor→PatchGen với mocked LLM |
| MainTest | 12 | CLI argument parsing, tùy chọn, giá trị mặc định |

### Chạy test của một module cụ thể

```bash
# Chỉ chạy test của Detector
./gradlew test --tests "com.guppy.detector.*"

# Chỉ chạy test của Pipeline integration
./gradlew test --tests "com.guppy.PipelineIntegrationTest"
```

## Báo cáo kết quả

### Console output

```
============================================================
GUPPY Pipeline Report
============================================================

Summary:
  Total usages processed: 5
  Successful: 4
  Failed: 1
  Success rate: 80.0%

------------------------------------------------------------
Details:

  1. android.content.res.Resources.getColor(int)
     File: ./app/src/main/java/MainActivity.kt:16
     Status: PASS
     Version check: Yes
     Explanation: Added SDK_INT check to use ContextCompat.getColor on API 23+

  2. android.net.ConnectivityManager.getActiveNetworkInfo()
     File: ./app/src/main/java/MainActivity.kt:25
     Status: FAIL
     Reason: Still failing after 5 refinement iteration(s)

============================================================
```

### JSON output

```json
{
  "totalUsages": 5,
  "successCount": 4,
  "failureCount": 1,
  "successRate": 80.0,
  "results": [
    {
      "filePath": "./app/src/main/java/MainActivity.kt",
      "lineNumber": 16,
      "deprecatedApi": "android.content.res.Resources.getColor(int)",
      "replacementApi": "ContextCompat.getColor(Context, int)",
      "success": true,
      "hasVersionCheck": true,
      "patchExplanation": "...",
      "failureReason": "",
      "validationResults": [
        {"apiLevel": 22, "passed": true, "error": ""},
        {"apiLevel": 23, "passed": true, "error": ""}
      ]
    }
  ]
}
```

## Cơ sở lý thuyết

### Bài báo gốc

**"Automated Update of Android Deprecated API Usages with Large Language Models"** (GUPPY)
- Arxiv: 2411.04387
- Sử dụng GPT-4 để tự động cập nhật deprecated API
- Đạt 331/360 (91.9%) trên benchmark cũ, 139/156 (89.1%) trên dataset mới
- Vượt trội AndroEvolve (SOTA trước đó)

### Điểm khác biệt so với paper gốc

| Khía cạnh | GUPPY (paper) | Triển khai này |
|-----------|---------------|----------------|
| Ngôn ngữ | Python | Kotlin |
| LLM | GPT-4 (OpenAI) | Claude (Anthropic) |
| Detector | Giả định biết trước | Tự động quét bằng regex + JSON DB |
| Patch Applier | Không có | Có, với backup/restore |
| Report | Không có | JSON + text output |
| CLI | Không có | Đầy đủ với argument parsing |
| Demo | Không có | Demo tương tác không cần API key |
| Test | Không có unit test | 130 tests |

### Nguyên lý hoạt động

1. **Prompt Engineering có cấu trúc**: Prompt không chỉ yêu cầu "thay API", mà yêu cầu "thay + giữ tương thích ngược + dùng Build.VERSION.SDK_INT"
2. **Kiểm chứng bằng test**: LLM không chỉ đoán mò, mà sinh test để kiểm tra hành vi trên cả old và new API
3. **Tinh chỉnh lặp có hướng dẫn**: Khi test fail, phân tích lỗi cụ thể và đưa vào prompt để LLM sửa chính xác hơn
4. **Oracle đa mức**: Compile oracle (build thành công) + Test oracle (test pass) + Semantic check (có dùng replacement API không, có version check không)

## Hạn chế

1. **Detector dựa trên regex**: Chỉ phát hiện được các pattern đơn giản. Không phân tích AST nên có thể false positive/negative
2. **Phụ thuộc chất lượng LLM**: Patch và test do LLM sinh, có thể không chính xác 100%
3. **Test pass chưa chắc patch đúng**: Như paper gốc chỉ ra, có trường hợp test pass nhưng patch vẫn chưa đầy đủ (false pass)
4. **Khó với case phức tạp**: Replacement API cần callback mới, object mới, hoặc logic ngữ cảnh phức tạp thì LLM có thể sinh code chưa đủ
5. **Validation cần Android SDK**: MultiApiValidator cần Gradle + Android SDK để chạy Robolectric test thực tế

## Hướng phát triển

1. **AST-based Detector**: Dùng Kotlin/Java parser (PSI, UAST) thay regex để tăng độ chính xác
2. **Regression Oracle mạnh hơn**: Kiểm tra semantic patch (có thật sự dùng replacement API không, có null object không)
3. **Differential Testing**: So sánh output/state trên old và new API level
4. **Mở rộng CSDL**: Tự động cập nhật deprecated API database từ Android API diff reports
5. **Tích hợp IDE**: Plugin cho Android Studio/IntelliJ
6. **Hỗ trợ nhiều LLM**: Cho phép cấu hình OpenAI GPT-4, Gemini bên cạnh Claude
7. **Batch processing**: Xử lý nhiều deprecated usage cùng API trong cùng file một lúc

## Tác giả

Dự án thực hiện trong khuôn khổ luận văn tốt nghiệp, triển khai lại và mở rộng pipeline từ bài báo GUPPY.
