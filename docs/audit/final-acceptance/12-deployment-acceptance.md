# Deployment, DevOps và vận hành

| Thành phần | Bằng chứng | Còn thiếu |
| --- | --- | --- |
| Docker dev | nova-postgres và nova-mosquitto healthy khi đọc docker ps | Kiểm restore, rotation và soak |
| PostgreSQL/Flyway | Testcontainers và bảng khai báo V1–V6 | Restore theo RPO/RTO; dump thử trên môi trường cô lập |
| Schema ai/pgvector | Compose checkpoint xác nhận Alembic; migration tạo bảng vector | Chuỗi index/query/delete qua storage thật và chọn quality target |
| Java, Python, Web production images | Build 4 image cục bộ ở checkpoint | SBOM, image digest release và kiểm staging |
| Reverse proxy, TLS | Compose cô lập trước audit qua HTTPS, WSS, route isolation, MQTT/TLS CA tạm | Domain, CA thật, renew, log redaction full chain |
| Health/readiness | Docker health và API health; AI mock test | SLO, alert routing, cold/failure/restore |
| Persistent storage, backup/restore | Volumes khai báo, raw Xiaozhi backup kiểm riêng | Diễn tập restore DB và lưu backup ngoài workstation |
| Logs/observability | Health, container/app logs và số benchmark | Metrics/traces/dashboards, cảnh báo, tài liệu khắc phục |
| CI/CD | Workflow trong working tree cho docs, Java, Python, Web, mobile, firmware, Compose | Remote CI cho đúng source audit; không có deployment public |
| Release artifacts | APK debug ký v2, firmware build, Web dist | APK/AAB production ký đúng khóa, verified OTA, final tag và release notes |

Phép đo Compose lịch sử dùng 30 GET danh sách OTA sau auth, mỗi request dùng kết nối TLS mới qua loopback. Checkpoint cuối của luồng trước audit ghi p50/p95 25,4/49,2 ms, backend 442,1 MiB, AI 54,55 MiB, Postgres 44,09 MiB. Sau khi mở rộng WSS mock robot trong phiên triển khai trước audit, một lần đo ghi 62,7/116,3 ms và 390,1/52,48/45,28 MiB. Khác tải máy, các số này chỉ mô tả phép đo cục bộ. Không suy luận công suất production hoặc độ ổn định dài hạn.

Trong đợt nghiệm thu, không gọi smoke helper có lệnh dọn volume Docker. Trạng thái Compose production trong audit kế thừa evidence cục bộ đã ghi, còn Java Testcontainers chạy trên hạ tầng thử do bộ test quản lý. [Workflow](../../../.github/workflows/ci.yml) · [Compose production](../../../infrastructure/docker-compose.prod.yml) · [Checkpoint](../../00-project-status/phase-9-progress-report.md) · [Evidence](evidence/results.md)
