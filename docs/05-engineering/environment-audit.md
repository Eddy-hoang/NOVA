# Environment Audit — Kiểm tra Môi trường Phát triển Windows

> **Ngày kiểm tra:** 2026-12-01  
> **Script tái lập:** [audit-environment.ps1](../../scripts/audit-environment.ps1)

---

## 1. Thông số Phần cứng & Hệ điều hành Máy Phát triển

| Thành phần | Giá trị Quan sát Thực tế | Ghi chú cho NOVA AIoT |
| :--- | :--- | :--- |
| **OS** | `Microsoft Windows 11 Home Single Language 10.0.26200 (64-bit)` | Hỗ trợ WSL2 + Docker Desktop |
| **CPU** | `13th Gen Intel(R) Core(TM) i5-13420H` (8 Cores / 12 Logical) | Đủ mạnh cho Spring Boot + Docker + Whisper CPU (`small` / `base`) |
| **RAM** | `15.68 GB` tổng (lúc audit còn `0.94 GB` trống) | **Cảnh báo:** Cần tắt bớt app nặng trước khi chạy Docker (Postgres+Mosquitto) + IDE + LLM local cùng lúc |
| **Disk** | `C:` 59.10 GB free / 279.40 GB · `D:` 113.17 GB free / 195.31 GB | Đủ dung lượng (nên lưu Docker images/models lớn nếu cần trên ổ còn nhiều chỗ) |
| **GPU / CUDA** | `Intel(R) UHD Graphics` (Driver `32.0.101.7088`) — **Không có GPU NVIDIA / CUDA** | **Bắt buộc dùng profile CPU-only** cho Local AI hoặc dùng `Mock`/`Cloud` provider |

---

## 2. Bảng Kiểm tra Công cụ Phát triển (Toolchain Status)

| Công cụ | Phiên bản / Vị trí Phát hiện | Trạng thái | Tương thích NOVA | Hành động Tiếp theo |
| :--- | :--- | :---: | :---: | :--- |
| **Git** | `2.47.1.windows.1` (`C:\Program Files\Git\cmd\git.exe`) | **Installed** | **Compatible** | Sẵn sàng (đã cấu hình `user.name` & `user.email`) |
| **Python (Host)** | `3.13.5` (`C:\Users\LENOVO\AppData\Local\Programs\Python\Python313\python.exe`) | **Installed** | **Not Verified** cho full AI stack | Giữ nguyên trên host; dùng `.venv-tools` cho Phase 1; cài thêm **Python 3.12** cho `apps/ai-engine` |
| **Python 3.12** | Không thấy qua `py -0p` | **Missing** | **Compatible** (Khuyến nghị) | **Action Required:** Cài song song Python 3.12 trước Phase 3 |
| **Node.js & npm** | `Node v22.17.0` / `npm 10.9.2` (`D:\nodejs\`) | **Installed** | **Compatible** | Sẵn sàng cho Phase 5 (React + Vite) |
| **Docker CLI & Compose** | `Docker 29.7.2` / `Docker Compose v5.3.1` | **Installed** | **Compatible** | **Action Required:** Mở Docker Desktop daemon khi chạy hạ tầng |
| **Docker Daemon** | Pipe `dockerDesktopLinuxEngine` chưa chạy lúc audit | **Action Required** | — | Khởi động Docker Desktop thủ công trước Phase 2 |
| **WSL2** | `Ubuntu` (Default Version: 2) | **Installed** | **Compatible** | Sẵn sàng cho Docker Desktop backend |
| **Java JDK 21 (Temurin)** | Không có trên `PATH`; `JAVA_HOME = <unset>` | **Missing** | — | **Action Required:** Cài Eclipse Temurin JDK 21 LTS trước Phase 2 |
| **Maven / Wrapper** | Không có trên `PATH` | **Missing** | — | **Action Required:** Sinh `mvnw` trong `apps/backend` ở Phase 2 |
| **CMake & Ninja** | `CMake 4.4.4`, `Ninja 1.13.2` (WinLibs WinGet) | **Installed** | **Compatible** (C/C++) | Hỗ trợ build công cụ C++; ESP-IDF dùng bộ quản lý riêng |
| **ESP-IDF & Toolchain** | `IDF_PATH = <unset>`, `idf.py` thiếu | **Missing** | — | **Action Required:** Cài ESP-IDF v5.x Windows Installer trước Phase 4 |
| **USB Serial Driver & COM11** | `USB-Enhanced-SERIAL CH343 (COM11)` (`wch.cn`) | **Installed** | **Compatible** | Đã nhận chip cầu nối CH343 trên `COM11` |
| **Flutter & Dart SDK** | Không tìm thấy | **Missing** | — | **Action Required:** Cài khi bước vào Phase 6 (Mobile) |
| **Android SDK / `adb`** | `ANDROID_HOME = <unset>` | **Missing** | — | **Action Required:** Cài Android Studio / SDK trước Phase 6 |
| **Blender** | Không tìm thấy | **Missing** | — | **Action Required:** Cài ở Phase 9 (Digital Twin & Vỏ 3D) |
| **mmdc (Mermaid CLI)** | Không tìm thấy trên `PATH` | **Missing / Not Verified** | — | Không bắt buộc; có thể kiểm tra render trên VS Code / Mermaid Live |
