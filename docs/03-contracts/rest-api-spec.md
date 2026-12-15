# REST API Specification — NOVA AIoT (Design-Only)

> **Phase 0 · Design-Only / Planned.** Đây là thiết kế ban đầu. Dùng [bản đồ mã nguồn và kiểm thử](../README.md) để kiểm tra từng phần trong bản checkout của bạn.
> **Chuẩn OpenAPI:** OpenAPI 3.1.0 ([public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml) và [internal-ai-api.v1.yaml](../../packages/api-contracts/internal-ai-api.v1.yaml))  
> **Chuẩn lỗi HTTP:** **RFC 9457 Problem Details for HTTP APIs** (`Content-Type: application/problem+json`)

---

## 1. Quy ước Phiên bản & Đường dẫn (Versioning & Routing)
- **Public API (Web React & Mobile Flutter → Spring Boot):** `/api/v1/...`
- **Internal AI API (Spring Boot → Python FastAPI):** `/internal/v1/...` (chỉ truy cập trên mạng nội bộ/loopback, có Service Auth).
- Mọi breaking change trong tương lai phải tăng major version (`/api/v2/...`), không tự ý phá vỡ schema v1.

---

## 2. Chuẩn Phản hồi Lỗi — RFC 9457 Problem Details
Thay thế RFC 7807 cũ bằng **RFC 9457**. Mọi phản hồi `4xx` / `5xx` trả về `Content-Type: application/problem+json`:

```json
{
  "type": "https://nova.aiot.local/problems/device-ownership-denied",
  "title": "Forbidden Device Access",
  "status": 403,
  "detail": "User does not own or have permission to control device 'dev-lamp-01'.",
  "instance": "/api/v1/devices/dev-lamp-01/commands",
  "requestId": "0193a5c2-7b31-7e12-8a4f-9b2d3e4f5a6b",
  "timestamp": "2026-12-01T15:00:00Z",
  "errorCode": "IOT_FORBIDDEN"
}
```

### Trường mở rộng bắt buộc trong NOVA Problem Details
- `requestId`: UUID dùng để truy vết log xuyên suốt Web → Java → Python.
- `timestamp`: Thời điểm ISO-8601 UTC.
- `errorCode`: Mã lỗi machine-readable ổn định (ví dụ `AUTH_INVALID_CREDENTIALS`, `VALIDATION_FAILED`, `AI_PROVIDER_TIMEOUT`).
- `errors` *(tùy chọn cho 400/422)*: Danh sách lỗi từng trường (`field`, `message`).

---

## 3. Headers Chuẩn, Idempotency, Pagination & Cancellation

| Header | Chiều | Ý nghĩa |
| :--- | :--- | :--- |
| `Authorization: Bearer <jwt>` | Client → Java | Xác thực người dùng cho mọi endpoint ngoài `/auth/*` và `/health` |
| `X-Internal-Auth: Bearer <svc-jwt>` | Java → Python | Xác thực service-to-service cho `/internal/v1/*` |
| `X-Request-Id` | Xuyên suốt | ID truy vết toàn chuỗi gọi |
| `X-Idempotency-Key` | Client/Java → Server | Bắt buộc cho `POST /api/v1/devices/{id}/commands` và các lời gọi tạo lệnh không muốn trùng lặp |

- **Pagination chuẩn:** `?page=0&size=20&sort=createdAt,desc` trả về `{ items: [...], page, size, totalElements, totalPages }`.
- **Timeout & Cancellation:** Java thiết lập deadline trên HTTP Client gọi Python (`10s` STT/TTS, `20s` Orchestrator Turn); khi Client hủy request hoặc Robot cancel phiên PTT, Java đóng HTTP connection / gửi cancel signal để Python ngắt inference sớm.

---

## 4. Truy vết Endpoint ↔ SRS (API-to-SRS Traceability)

| Nhóm Endpoint | Contract File | SRS Mapping |
| :--- | :--- | :--- |
| `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout` | `public-api.v1.yaml` | `FR-AUTH-01..04` |
| `GET /api/v1/users/me` | `public-api.v1.yaml` | `FR-AUTH-03` |
| `POST /api/v1/robots/pairing-tokens`, `POST /provision`, `GET /robots` | `public-api.v1.yaml` | `FR-ROBOT-01..03` |
| `GET/POST /api/v1/devices`, `POST /api/v1/devices/{deviceId}/commands` | `public-api.v1.yaml` | `FR-IOT-01..04` |
| `GET/POST /api/v1/conversations`, `POST /{conversationId}/messages` | `public-api.v1.yaml` | `FR-CONV-01..02` |
| `POST /api/v1/learning/pomodoros`, `POST /{sessionId}/pause`, `GET/POST /reminders` | `public-api.v1.yaml` | `FR-LEARN-01..03` |
| `GET /api/v1/health` | `public-api.v1.yaml` | `NFR-OBS-01` |
| `POST /internal/v1/speech/stt`, `POST /tts` | `internal-ai-api.v1.yaml` | `FR-AI-01` |
| `POST /internal/v1/orchestrator/turn` | `internal-ai-api.v1.yaml` | `FR-AI-02..03` |
| `POST /internal/v1/rag/documents`, `DELETE /{docId}`, `POST /query` | `internal-ai-api.v1.yaml` | `FR-AI-04` |
| `POST /internal/v1/vision/analyze` | `internal-ai-api.v1.yaml` | `FR-AI-05` |
