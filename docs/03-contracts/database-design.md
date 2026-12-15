# Database Design — PostgreSQL 16 + pgvector (Design-Only)

> **Phase 0 · Design-Only / Planned.** Đây là thiết kế ban đầu. Dùng [bản đồ mã nguồn và kiểm thử](../README.md) để kiểm tra từng phần trong bản checkout của bạn.

---

## 1. Kiến trúc Phân tách Schema & Phân quyền Cấp Database
Toàn hệ thống sử dụng chung một cụm **PostgreSQL 16 + extension `pgvector`**, nhưng **tách cứng quyền sở hữu** thành 2 schema độc lập với 4 tài khoản/role riêng biệt:

| Database Role | Schema sở hữu | Công cụ Migration | Quyền hạn thực tế (Least Privilege) |
| :--- | :--- | :--- | :--- |
| `nova_core_migrator` | `core` | **Flyway** (Java) | `CREATE, ALTER, DROP` bảng/index trong schema `core` |
| `nova_core_app` | `core` | — (Runtime) | Chỉ `SELECT, INSERT, UPDATE, DELETE` trên `core.*`; **CẤM** truy cập `ai.*` |
| `nova_ai_migrator` | `ai` | **Alembic** (Python) | `CREATE, ALTER, DROP` bảng/index trong schema `ai` |
| `nova_ai_app` | `ai` | — (Runtime) | Chỉ `SELECT, INSERT, UPDATE, DELETE` trên `ai.*`; **CẤM** truy cập `core.*` |
| `postgres` (Admin) | Toàn hệ thống | Thủ công / Hạ tầng | Chỉ dùng lúc khởi tạo cluster, role, backup/restore; **CẤM** dùng trong runtime app |

### Ràng buộc Bất biến
- **KHÔNG tạo Foreign Key xuyên schema** (ví dụ `ai.document_chunks` không đặt FK tới `core.users`). Các cột `tenant_id`, `document_id`, `conversation_id` trong schema `ai` là định danh logic (`UUID`), được xác thực và đồng bộ qua Internal API `/internal/v1/...`.
- **Tenant Isolation:** Mọi bảng nghiệp vụ và bảng vector đều có cột `tenant_id` (`UUID NOT NULL`) và chỉ mục tương ứng.

---

## 2. Sơ đồ Thực thể Quan hệ (ERD — Schema `core` & Schema `ai`)

```mermaid
erDiagram
    TENANTS ||--o{ USERS : has
    USERS ||--o{ REFRESH_TOKENS : owns
    TENANTS ||--o{ ROBOTS : owns
    TENANTS ||--o{ IOT_DEVICES : owns
    IOT_DEVICES ||--o{ IOT_COMMAND_LOGS : receives
    TENANTS ||--o{ CONVERSATIONS : contains
    CONVERSATIONS ||--o{ MESSAGES : has
    TENANTS ||--o{ POMODORO_SESSIONS : tracks
    TENANTS ||--o{ REMINDERS : schedules
    TENANTS ||--o{ LEARNING_DOCUMENTS : uploads
    TENANTS ||--o{ AUDIT_LOGS : records

    TENANTS {
        uuid id PK
        string name
        timestamptz created_at
    }
    USERS {
        uuid id PK
        uuid tenant_id FK
        string email UK
        string password_hash
        string role
        string status
        timestamptz created_at
    }
    ROBOTS {
        uuid id PK
        uuid tenant_id FK
        string hardware_uid UK
        string name
        string status
        string emotion_state
        timestamptz last_seen_at
    }
    IOT_DEVICES {
        uuid id PK
        uuid tenant_id FK
        string device_code UK
        string name
        string device_type
        jsonb current_state
        string connectivity_status
    }
    IOT_COMMAND_LOGS {
        uuid id PK
        uuid tenant_id FK
        uuid device_id FK
        uuid idempotency_key UK
        string action
        jsonb payload
        string status
        timestamptz created_at
    }
    CONVERSATIONS {
        uuid id PK
        uuid tenant_id FK
        uuid user_id FK
        string title
        timestamptz created_at
    }
    MESSAGES {
        uuid id PK
        uuid conversation_id FK
        string role
        text content
        jsonb tool_calls
        timestamptz created_at
    }
    POMODORO_SESSIONS {
        uuid id PK
        uuid tenant_id FK
        uuid user_id FK
        int work_minutes
        int break_minutes
        string status
        timestamptz started_at
        timestamptz ends_at
    }
    LEARNING_DOCUMENTS {
        uuid id PK
        uuid tenant_id FK
        string filename
        string mime_type
        string indexing_status
        timestamptz created_at
    }
    AUDIT_LOGS {
        uuid id PK
        uuid tenant_id FK
        uuid actor_user_id
        string actor_type
        string action
        string resource_type
        uuid resource_id
        string outcome
        string request_id
        timestamptz created_at
    }
```

### Schema `ai` (Python FastAPI + SQLAlchemy + Alembic + `pgvector`)
```mermaid
erDiagram
    AI_DOCUMENTS ||--o{ AI_DOCUMENT_CHUNKS : splits_into
    AI_TENANT_MEMORIES {
        uuid id PK
        uuid tenant_id
        uuid user_id
        text summary_text
        vector embedding_1536
        timestamptz updated_at
    }
    AI_DOCUMENTS {
        uuid id PK
        uuid external_document_id UK
        uuid tenant_id
        string title
        string embedding_model
        int chunk_count
        timestamptz indexed_at
    }
    AI_DOCUMENT_CHUNKS {
        uuid id PK
        uuid ai_document_id FK
        uuid tenant_id
        int chunk_index
        int page_number
        text content
        vector embedding_1536
        jsonb metadata
    }
    AI_EVAL_RUNS {
        uuid id PK
        string suite_name
        string provider_name
        jsonb metrics
        timestamptz executed_at
    }
```

---

## 3. Chiến lược Chỉ mục (Indexing) & Hiệu năng
- **Schema `core`:**
  - Composite index `(tenant_id, created_at DESC)` trên `messages`, `audit_logs`, `iot_command_logs`.
  - Unique index trên `users(email)`, `robots(hardware_uid)`, `iot_command_logs(idempotency_key)`.
  - Partial index cho scheduler: `pomodoro_sessions(ends_at) WHERE status = 'RUNNING'` và `reminders(next_run_at) WHERE status = 'ACTIVE'`.
- **Schema `ai` (`pgvector`):**
  - Lưu ý: Số chiều vector (`vector(1536)` hoặc `vector(768)` / `vector(1024)`) phụ thuộc **Embedding Model** được chọn ở Phase 8 — hiện ghi nhận thông số mẫu `1536` / `TBD` theo model cuối cùng.
  - Dùng **HNSW index** (`vector_cosine_ops`) trên `ai.document_chunks(embedding)` kết hợp lọc `WHERE tenant_id = :tenantId`.

---

## 4. Sao lưu, Khôi phục & Lan truyền Xóa (Backup, Recovery & Deletion)
- **Backup định kỳ:** `pg_dump --format=custom` toàn cluster (hoặc tách từng schema `--schema=core` và `--schema=ai`), lưu giữ tối thiểu 7 bản gần nhất theo ngày trong môi trường triển khai.
- **Deletion Propagation:** Khi Java xóa `core.learning_documents` hoặc xóa tài khoản `tenant`, Java giữ một bản ghi outbox/task nội bộ và gọi `DELETE /internal/v1/rag/documents/{externalDocumentId}` (hoặc `/internal/v1/tenants/{tenantId}/data`) sang Python để xóa sạch vector trong `ai.*`.
