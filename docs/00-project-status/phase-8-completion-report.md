# Phase 8 Progress & Backend/AI Engine Completion Report — RAG, Consented Memory, Vision/OCR & AI Learning

> **Ngày:** 2026-12-11  
> **Trạng thái:** **DONE (Backend + AI Engine + Web Integration Verified; Voice Phase B `P8-03` BLOCKED on `P4-06`)** — chỉ báo cáo kết quả đã quan sát trực tiếp từ công cụ.  
> **Phạm vi đã xác minh:** Java Backend (`V5` schema `core` + Knowledge/RAG, Consented Memory, Vision/OCR, AI Tutor, Quizzes, Flashcards, Learning Analytics), Python AI Engine (schema `ai` Alembic `ai.document_chunks` `pgvector` + in-memory fallback, strict tenant isolation, prompt-injection defense, Vision/OCR magic-byte & size guards, Tutor/Quiz/Flashcards), OpenAPI 3.1 (`public-api.v1.yaml` + `internal-ai-api.v1.yaml`), và Web UI Phase 8 (`apps/web/`).  
> **Giới hạn ghi nhận trung thực:** Chưa chạy `alembic upgrade head` trực tiếp trên PostgreSQL (cần cài optional extra `db`: `alembic`, `sqlalchemy`, `psycopg[binary]`), và Voice Phase B (`P8-03`) giữ trạng thái `BLOCKED` do phụ thuộc benchmark âm thanh vật lý `P4-06`.

---

## 1. Kiến trúc & Phạm vi Đã Triển Khai

Ranh giới **Option B** tiếp tục được bảo toàn tuyệt đối:
- **Java Spring Boot (`apps/backend`)** độc quyền schema `core` (`Flyway V5`), JWT/RBAC, cách ly `tenant_id`, ép buộc `consentGranted=true` trước khi lưu `memory_items`, kiểm soát loại tệp/kích thước ảnh upload, ghi `audit_logs`, và chấm điểm Quiz phía server.
- **Python FastAPI (`apps/ai-engine`)** độc quyền schema `ai` (`Alembic 0001_phase8_ai_rag_chunks`), cung cấp 7 endpoint nội bộ `/internal/v1/{rag,vision,learning}/*` sau xác thực JWT nội bộ (`verify_internal_service_auth`), tuyệt đối không chạm schema `core` và không gọi API trả phí trong bộ test.

| Thành phần | Đường dẫn | Trạng thái |
| :--- | :--- | :--- |
| Flyway `V5` (schema `core`) | [V5__phase8_knowledge_memory_learning.sql](../../apps/backend/src/main/resources/db/migration/V5__phase8_knowledge_memory_learning.sql) | `INTEGRATION_VERIFIED` |
| Java Knowledge / RAG | [KnowledgeController.java](../../apps/backend/src/main/java/com/nova/knowledge/KnowledgeController.java), [KnowledgeService.java](../../apps/backend/src/main/java/com/nova/knowledge/KnowledgeService.java) | `INTEGRATION_VERIFIED` |
| Java Consented Memory | [MemoryController.java](../../apps/backend/src/main/java/com/nova/memory/MemoryController.java), [MemoryService.java](../../apps/backend/src/main/java/com/nova/memory/MemoryService.java) | `INTEGRATION_VERIFIED` |
| Java Vision / OCR Proxy | [VisionController.java](../../apps/backend/src/main/java/com/nova/vision/VisionController.java), [VisionService.java](../../apps/backend/src/main/java/com/nova/vision/VisionService.java) | `INTEGRATION_VERIFIED` |
| Java AI Tutor, Quiz, Flashcards & Analytics | [LearningPhase8Controller.java](../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java), [LearningPhase8Service.java](../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Service.java) | `INTEGRATION_VERIFIED` |
| Java AI Engine Client | [AiEngineClient.java](../../apps/backend/src/main/java/com/nova/integration/ai/AiEngineClient.java), [AiEngineDtos.java](../../apps/backend/src/main/java/com/nova/integration/ai/AiEngineDtos.java) | `INTEGRATION_VERIFIED` |
| Python RAG (`pgvector` + fallback) | [apps/ai-engine/app/rag/service.py](../../apps/ai-engine/app/rag/service.py), [apps/ai-engine/app/api/v1/rag.py](../../apps/ai-engine/app/api/v1/rag.py) | `HOST_TEST_VERIFIED` |
| Python Vision/OCR & Learning | [apps/ai-engine/app/vision/service.py](../../apps/ai-engine/app/vision/service.py), [apps/ai-engine/app/learning/service.py](../../apps/ai-engine/app/learning/service.py) | `HOST_TEST_VERIFIED` |
| Alembic `ai.document_chunks` | [0001_phase8_ai_rag_chunks.py](../../apps/ai-engine/alembic/versions/0001_phase8_ai_rag_chunks.py) | `IMPLEMENTED` (`py_compile OK`) |
| OpenAPI 3.1 Contracts | [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml), [internal-ai-api.v1.yaml](../../packages/api-contracts/internal-ai-api.v1.yaml) | Validator `OK` |
| Web UI Phase 8 (`apps/web`) | [learningApi.ts](../../apps/web/src/api/learningApi.ts), [KnowledgePage.tsx](../../apps/web/src/pages/KnowledgePage.tsx), [LearningHubPage.tsx](../../apps/web/src/pages/LearningHubPage.tsx) | `HOST_TEST_VERIFIED` |

---

## 2. Bằng chứng Kiểm chứng Đã Quan Sát

| Hạng mục | Lệnh thực thi | Kết quả quan sát trực tiếp |
| :--- | :--- | :--- |
| Java Testcontainers (`pgvector:pg16`) | `.\mvnw.cmd test` (`apps/backend`) | **12 run, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS`, `01:20 min`; Flyway `V1`–`V5` áp dụng thành công trong `TenantMigrationTest`, `Phase8RagMemoryLearningIntegrationTest` đạt) |
| Python AI Engine | `pytest -q apps/ai-engine/tests` | **28 passed, 3 skipped, 0 failed** (`6.20s`, gồm 13 test mới trong [test_phase8_rag_vision_learning.py](../../apps/ai-engine/tests/unit/test_phase8_rag_vision_learning.py): cách ly tenant chéo, phòng thủ prompt injection, kiểm tra magic-byte/kích thước ảnh, kiểm tra cấu trúc Quiz lỗi, bảo vệ JWT `401`) |
| OpenAPI 3.1 Public | `openapi-spec-validator public-api.v1.yaml` | **OK** (`Exit 0`) |
| OpenAPI 3.1 Internal | `openapi-spec-validator internal-ai-api.v1.yaml` | **OK** (`Exit 0`) |
| Alembic Syntax Check | `py_compile alembic/env.py` & revision `0001` | **OK** (`Exit 0`; `alembic upgrade head` trực tiếp chưa chạy do optional extra `db` chưa cài trong `.venv`) |
| Web Phase 8 Typecheck & Build | `npm run typecheck` & `npm run build` (`apps/web`) | **`0` errors**, Vite `1678` modules, JS **497.30 kB** (`141.46 kB` gzip) |
| Web Phase 8 Tests | `npm test` (`vitest run`) | **6 files, 28/28 passed** (gồm 5 test mới trong [phase8-learning.test.tsx](../../apps/web/src/__tests__/phase8-learning.test.tsx)) |

---

## 3. Hạng mục Kế tiếp

1. **Hoàn thiện Phase 8 Web UI (`apps/web`):** Trang Knowledge Base & RAG Q&A (hiển thị trích dẫn), Memory & Privacy Manager (consent toggle + xóa), AI Tutor, Quiz & Flashcards, Learning Analytics (số liệu DB thật), và Vision/OCR Upload + bộ test Vitest.
2. **Triển khai Phase 9:** Tạo mô hình 3D bằng Blender 5.2 (`hardware/3d-models/nova_robot.{blend,glb,stl}`), Three.js Digital Twin trong `apps/web`, API quản lý OTA firmware an toàn (`V6`), CI/CD (`.github/workflows/ci.yml`), production Compose/Nginx, và bộ tài liệu release **NOVA v1.0**.
3. **Giữ trung thực các Blocker ngoài phạm vi phần mềm cục bộ:** Phase 4 Flash vật lý (`COM11`), Phase 6 Flutter/Android SDK (`flutter`, `dart`, `adb`), và Voice Phase B (`P8-03`).

Xem thêm [master-execution-plan.md](./master-execution-plan.md) và [project-progress.md](./project-progress.md).
