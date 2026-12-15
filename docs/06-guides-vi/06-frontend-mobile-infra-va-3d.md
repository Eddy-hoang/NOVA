# Giáo trình 06: React, TypeScript, Flutter, PostgreSQL, Docker, Blender, Three.js & WebGL

> **Trạng thái áp dụng trong NOVA:** Giáo trình nền tảng cho Web (`apps/web`), Mobile (`apps/mobile`), Data/Infra (`infrastructure/`) và Digital Twin 3D (Phase 9).

**Thực hành** · [Chạy test giao diện và kết nối dịch vụ local](09-thuc-hanh-local.md) · [Bản đồ dự án](../README.md)

---

## 1. Web Frontend: React + Vite + TypeScript + Tailwind CSS
- **React:** Thư viện UI hướng thành phần (Component-based), cập nhật giao diện hiệu quả nhờ Virtual DOM và state hooks (`useState`, `useEffect`).
- **Vite:** Công cụ build thế hệ mới dùng ES Modules gốc giúp khởi động server dev trong tích tắc (thay thế hoàn toàn nhu cầu dùng Next.js vì NOVA là Dashboard SPA sau đăng nhập).
- **TypeScript:** Bổ sung hệ thống kiểu tĩnh cho JavaScript, phát hiện sai tên trường API ngay lúc viết code thay vì chờ chạy trình duyệt.

## 2. Mobile App: Flutter + Dart + Riverpod
- **Flutter:** Framework đa nền tảng (Android/iOS) của Google biên dịch trực tiếp ra mã máy ARM và tự vẽ UI qua engine đồ họa riêng, cho hiệu năng 60–120 fps.
- **Dart & Riverpod:** Ngôn ngữ Dart mạnh về bất đồng bộ (`Future`, `Stream` rất hợp với REST và WebSocket); **Riverpod** quản lý state sạch sẽ, dễ tách tầng gọi API và dễ unit test.

## 3. PostgreSQL & Docker
- **PostgreSQL:** Hệ quản trị cơ sở dữ liệu quan hệ chuẩn mực, hỗ trợ mạnh `JSONB` (lưu linh hoạt trạng thái thiết bị IoT) và extension `pgvector` (lưu vector AI) cùng hệ thống Role/Schema cô lập chặt chẽ (`core` vs `ai`).
- **Docker & Docker Compose:** Đóng gói từng dịch vụ (PostgreSQL, Mosquitto, Spring Boot, FastAPI, Nginx) thành container chạy đồng nhất trên Windows, Linux và CI, tránh cảnh *"máy em chạy được mà máy thầy lỗi"*.

---

## 4. Đồ họa 3D & Digital Twin: Blender, WebGL, Three.js & glTF/GLB

```mermaid
flowchart LR
    BL["Blender<br/>Thiết kế vỏ & Khớp robot"] -->|".STL / .3MF"| PR["Máy in 3D FDM<br/>Vỏ robot vật lý"]
    BL -->|".GLB (glTF 2.0 Binary)"| TH["Three.js + WebGL<br/>Hiển thị trên trình duyệt React"]
    WS["WSS Events từ Java"] --> TH
```

- **Blender:** Phần mềm thiết kế 3D mã nguồn mở miễn phí, dùng để dựng hình vỏ robot NOVA (tách các chi tiết lắp màn hình, loa, micro) vừa để **in 3D vật lý**, vừa xuất sang web.
- **WebGL:** API đồ họa 3D cấp thấp chạy trực tiếp trên GPU trong trình duyệt thông qua thẻ `<canvas>`.
- **Three.js:** Thư viện JavaScript bọc trên WebGL giúp dựng Scene, Camera, Ánh sáng và nạp model 3D dễ dàng mà không phải viết shader GLSL thủ công từ đầu.
- **glTF / GLB:** Định dạng chuẩn "JPEG của thế giới 3D" (`.glb` là bản nhị phân gọn nhẹ chứa cả mesh, vật liệu PBR và animation), lý tưởng để tải vào Three.js hiển thị trạng thái Digital Twin theo thời gian thực.

---

## 5. Lỗi thường gặp & Nguồn tham khảo
- **Lỗi thường gặp:** Xuất file `.glb` từ Blender quên áp dụng Scale/Rotation (`Ctrl+A -> Apply All Transforms`) hoặc để số lượng đa giác quá lớn (> 200k triangles) làm giật trình duyệt Web.
- **Nguồn tham khảo:** [React Docs](https://react.dev/), [Vite Guide](https://vite.dev/guide/), [Flutter Docs](https://docs.flutter.dev/), [Three.js Manual](https://threejs.org/manual/), [Blender Manual](https://docs.blender.org/manual/en/latest/).
