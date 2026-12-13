# NOVA AIoT — 3D Enclosure & Digital Twin Assets (Blender 5.2)

> **Mechanical Verification Notice:** Các kích thước hiện tại (`92 mm × 88 mm × 96 mm`, scale STL theo mm) là **mô hình vỏ ý tưởng (Conceptual Enclosure)** dùng cho trình diễn Digital Twin WebGL/Three.js và tham chiếu cơ khí ban đầu. **Bắt buộc đo thước kẹp (caliper) thực tế** đối với bo ESP32-S3-WROOM-1-N16R8-CAM, màn hình LCD, loa MAX98357A, micro INMP441 và cụm pin/USB-C trước khi in 3D sản xuất hàng loạt.

## Tệp đã tạo
- [generate_nova_robot.py](./generate_nova_robot.py) — Script Blender Python tái lập hoàn toàn mô hình (`--background --python`).
- `nova_robot.blend` — File nguồn Blender 5.2.3 LTS gồm vỏ thân, đế chống trượt, viền LCD, mặt phẳng `NovaFaceScreen` ánh xạ UV cho `CanvasTexture` Three.js, cụm camera `OV3660`, nút PTT, lỗ micro `INMP441`, loa hai bên `MAX98357A` và cổng USB-C phía sau.
- `nova_robot.glb` — Mô hình glTF 2.0 chuẩn hóa trục `+Y up` dùng trực tiếp cho Three.js Digital Twin (được sao chép sang `apps/web/public/models/nova_robot.glb`).
- `nova_robot.stl` — Lưới in 3D (đơn vị milimét, `global_scale=1000.0`).

## Lệnh tái tạo
```powershell
& "C:\Program Files\Blender Foundation\Blender 5.2\blender.exe" --background --python hardware/3d-models/generate_nova_robot.py
```
