# NOVA AIoT — 3D Enclosure & Digital Twin Assets (Blender 5.2)

> **Mechanical Verification Notice:** Các kích thước hiện tại (`92 mm × 88 mm × 96 mm`, scale STL theo mm) là **mô hình vỏ ý tưởng (Conceptual Enclosure)** dùng cho trình diễn Digital Twin WebGL/Three.js và tham chiếu cơ khí ban đầu. Thông số phần cứng tham chiếu đã được ghi nhận tại [hardware-kit-datasheet.md](../../docs/05-engineering/hardware-kit-datasheet.md): carrier board `41.1 × 77.2 mm`, LCD `1.54TFT-SPI-ST7789 Ver:1.1` (`32.0 × 43.7 × 2.58 mm`, vùng hiển thị `27.72 × 27.72 mm`), loa `3010/3013` (`Ø30 mm`, bước chân `15 mm`), và FPC camera `21.00 mm` (`8.0 × 8.0 × 5.30 mm`). **Vẫn cần đo kiểm dung sai lắp ghép thực tế (caliper)** khi xuất bản in `.STL` cuối cùng.

## Tệp đã tạo
- [generate_nova_robot.py](./generate_nova_robot.py) — Script Blender Python tái lập hoàn toàn mô hình (`--background --python`).
- `nova_robot.blend` — File nguồn Blender 5.2.3 LTS gồm vỏ thân, đế chống trượt, viền LCD, mặt phẳng `NovaFaceScreen` ánh xạ UV cho `CanvasTexture` Three.js, cụm camera `OV3660`, nút PTT, lỗ micro `INMP441`, loa hai bên `MAX98357A` và cổng USB-C phía sau.
- `nova_robot.glb` — Mô hình glTF 2.0 chuẩn hóa trục `+Y up` dùng trực tiếp cho Three.js Digital Twin (được sao chép sang `apps/web/public/models/nova_robot.glb`).
- `nova_robot.stl` — Lưới in 3D (đơn vị milimét, `global_scale=1000.0`).

## Lệnh tái tạo
```powershell
& "C:\Program Files\Blender Foundation\Blender 5.2\blender.exe" --background --python hardware/3d-models/generate_nova_robot.py
```
