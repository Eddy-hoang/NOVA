# Environment Installation Guide — Hướng dẫn Cài đặt Môi trường Chuẩn (Windows)

> **Nguyên tắc:** Tài liệu này hướng dẫn người dùng tự cài đặt từng công cụ theo đúng pha cần dùng (**không cài ồ ạt tất cả cùng lúc**), bảo đảm tính cô lập và tái lập (`reproducible`).

---

## 1. Thứ tự Cài đặt Khuyến nghị theo Phase

1. **Ngay để hoàn thiện hạ tầng & chuẩn bị Phase 2:**
   - Khởi động **Docker Desktop** (đã cài sẵn) → chờ trạng thái *Engine running*.
   - Cài **Eclipse Temurin JDK 21 LTS**.
2. **Khi bắt đầu Phase 1–4 (Hardware & Firmware):**
   - Cài **ESP-IDF v5.3.x / v5.4.x** (Windows Offline/Online Installer chính thức từ Espressif).
3. **Khi bắt đầu Phase 3 (AI Engine):**
   - Cài song song **Python 3.12** (không gỡ Python 3.13.5 của máy).
4. **Khi bắt đầu Phase 6 (Mobile) & Phase 9 (3D):**
   - Cài **Flutter + Android SDK** (Phase 6) và **Blender** (Phase 9).

---

## 2. Hướng dẫn Chi tiết Từng Công cụ

### 2.1. Cài đặt Eclipse Temurin JDK 21 LTS (Phase 2)
1. Mở PowerShell (không cần quyền Admin nếu dùng WinGet user scope) hoặc tải trực tiếp từ [Adoptium Temurin 21](https://adoptium.net/):
   ```powershell
   winget install EclipseAdoptium.Temurin.21.JDK
   ```
2. Đóng và mở lại cửa sổ terminal mới, sau đó kiểm tra:
   ```powershell
   java -version
   # Kết quả mong đợi: openjdk version "21.x.x" ... Eclipse Temurin
   ```
3. Kiểm tra `JAVA_HOME`: Nếu trình cài đặt chưa tự đặt, mở *Environment Variables* của Windows và trỏ `JAVA_HOME` tới thư mục JDK 21 (ví dụ `C:\Program Files\Eclipse Adoptium\jdk-21.x.x-hotspot`).
4. **Maven:** Không cần cài Maven global bắt buộc; ở Phase 2 chúng ta sẽ tích hợp **Maven Wrapper (`mvnw.cmd`)** ngay trong `apps/backend/`.

### 2.2. Cài đặt Python 3.12 Song song (Phase 3)
1. Cài Python 3.12 từ [python.org](https://www.python.org/downloads/) hoặc WinGet (**nhớ bỏ chọn ghi đè launcher nếu muốn giữ 3.13 làm mặc định, hoặc quản lý qua `py -3.12`**):
   ```powershell
   winget install Python.Python.3.12
   py -0p
   ```
2. Tạo môi trường ảo cô lập cho `apps/ai-engine`:
   ```powershell
   py -3.12 -m venv d:\AIOT\apps\ai-engine\.venv
   ```

### 2.3. Cài đặt ESP-IDF v5.x (Phase 1 / Phase 4)
1. Tải **ESP-IDF Windows Installer** bản ổn định v5.3.x hoặc v5.4.x từ [dl.espressif.com/dl/esp-idf](https://dl.espressif.com/dl/esp-idf/).
2. Trong trình cài đặt, chọn thư mục đích ngắn không có dấu cách (ví dụ `C:\Espressif\`) và chọn chip target **ESP32-S3**.
3. Sau khi cài xong, mở **ESP-IDF PowerShell / Command Prompt** do bộ cài tạo ra (nó tự nạp `IDF_PATH` cô lập mà không làm bẩn `PATH` Windows).

### 2.4. Kiểm tra lại Toàn bộ Môi trường
Chạy script kiểm tra an toàn của dự án bất cứ lúc nào:
```powershell
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\audit-environment.ps1
```
