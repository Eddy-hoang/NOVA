# Kiểm kê theo mã Java và migration

- 72 khai báo REST theo method + path có prefix tĩnh, không tính Actuator, WS hoặc Spring error mapping.
- 16 package cấp một có Java source. audit, auth, automation, common, conversation, integration, iot, knowledge, learning, memory, ota, realtime, robot, security, user, vision.
- 6 Flyway migrations, 30 bảng nghiệp vụ core khai báo. audit_logs, automation_rules, automation_runs, conversations, device_commands, device_credentials, device_events, device_pairing_sessions, device_settings, firmware_releases, flashcard_decks, flashcards, iot_devices, knowledge_documents, memory_items, messages, pomodoro_sessions, quiz_attempts, quizzes, refresh_tokens, reminders, robots, rooms, scenes, telemetry, tenants, tutor_sessions, user_roles, users, vision_analyses. Không tính bảng metadata Flyway/Alembic.
- Các cột W/M/T là đối sánh path tĩnh từ Web client, Mobile source và Java test. Dấu — nghĩa là phép dò không tìm thấy đường dẫn, có thể có ghép chuỗi hoặc coverage gián tiếp. Dấu có cũng chưa xác nhận đúng method, nhánh, hay assertion. Đây là danh sách cần rà tiếp, không phải coverage metric.

| Method | Path | Web | Mobile | Test Java | Controller |
| --- | --- | --- | --- | --- | --- |
| DELETE | /api/v1/automations/{ruleId} | có | — | — | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| DELETE | /api/v1/knowledge/documents/{documentId} | có | — | — | [KnowledgeController](../../../../apps/backend/src/main/java/com/nova/knowledge/KnowledgeController.java) |
| DELETE | /api/v1/learning/flashcards/decks/{deckId} | có | — | — | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| DELETE | /api/v1/memory/{memoryId} | có | — | — | [MemoryController](../../../../apps/backend/src/main/java/com/nova/memory/MemoryController.java) |
| DELETE | /api/v1/reminders/{reminderId} | có | — | — | [ReminderController](../../../../apps/backend/src/main/java/com/nova/learning/ReminderController.java) |
| DELETE | /api/v1/rooms/{roomId} | có | — | — | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| DELETE | /api/v1/scenes/{sceneId} | có | — | — | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| GET | /api/v1/automations | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| GET | /api/v1/automations/{ruleId} | có | — | — | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| GET | /api/v1/automations/{ruleId}/runs | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| GET | /api/v1/conversations | có | có | có | [ConversationController](../../../../apps/backend/src/main/java/com/nova/conversation/ConversationController.java) |
| GET | /api/v1/conversations/{conversationId}/messages | có | — | có | [ConversationController](../../../../apps/backend/src/main/java/com/nova/conversation/ConversationController.java) |
| GET | /api/v1/devices | có | có | có | [IotDeviceController](../../../../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java) |
| GET | /api/v1/devices/{deviceId} | có | — | — | [IotDeviceController](../../../../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java) |
| GET | /api/v1/devices/{deviceId}/commands/{commandId} | có | — | — | [IotDeviceController](../../../../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java) |
| GET | /api/v1/devices/{deviceId}/telemetry | có | — | có | [IotDeviceController](../../../../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java) |
| GET | /api/v1/health | có | có | có | [HealthController](../../../../apps/backend/src/main/java/com/nova/common/HealthController.java) |
| GET | /api/v1/knowledge/documents | có | — | có | [KnowledgeController](../../../../apps/backend/src/main/java/com/nova/knowledge/KnowledgeController.java) |
| GET | /api/v1/learning/analytics | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| GET | /api/v1/learning/flashcards/decks | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| GET | /api/v1/learning/quizzes | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| GET | /api/v1/learning/tutor/sessions | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| GET | /api/v1/memory | có | — | có | [MemoryController](../../../../apps/backend/src/main/java/com/nova/memory/MemoryController.java) |
| GET | /api/v1/ota/releases | có | — | có | [OtaController](../../../../apps/backend/src/main/java/com/nova/ota/OtaController.java) |
| GET | /api/v1/pomodoro/sessions | có | — | có | [PomodoroController](../../../../apps/backend/src/main/java/com/nova/learning/PomodoroController.java) |
| GET | /api/v1/pomodoro/stats | có | — | có | [PomodoroController](../../../../apps/backend/src/main/java/com/nova/learning/PomodoroController.java) |
| GET | /api/v1/reminders | có | — | có | [ReminderController](../../../../apps/backend/src/main/java/com/nova/learning/ReminderController.java) |
| GET | /api/v1/robots | có | có | có | [RobotController](../../../../apps/backend/src/main/java/com/nova/robot/RobotController.java) |
| GET | /api/v1/robots/{robotId} | có | — | — | [RobotController](../../../../apps/backend/src/main/java/com/nova/robot/RobotController.java) |
| GET | /api/v1/robots/{robotId}/events | có | — | có | [RobotController](../../../../apps/backend/src/main/java/com/nova/robot/RobotController.java) |
| GET | /api/v1/rooms | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| GET | /api/v1/scenes | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| GET | /api/v1/scenes/{sceneId} | có | — | — | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| GET | /api/v1/users/me | có | có | có | [UserController](../../../../apps/backend/src/main/java/com/nova/user/UserController.java) |
| GET | /api/v1/vision/history | có | — | có | [VisionController](../../../../apps/backend/src/main/java/com/nova/vision/VisionController.java) |
| PATCH | /api/v1/automations/{ruleId} | có | — | — | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| PATCH | /api/v1/reminders/{reminderId} | có | — | — | [ReminderController](../../../../apps/backend/src/main/java/com/nova/learning/ReminderController.java) |
| PATCH | /api/v1/robots/{robotId}/settings | có | — | có | [RobotController](../../../../apps/backend/src/main/java/com/nova/robot/RobotController.java) |
| POST | /api/v1/auth/login | có | có | có | [AuthController](../../../../apps/backend/src/main/java/com/nova/auth/AuthController.java) |
| POST | /api/v1/auth/logout | có | có | — | [AuthController](../../../../apps/backend/src/main/java/com/nova/auth/AuthController.java) |
| POST | /api/v1/auth/refresh | có | có | có | [AuthController](../../../../apps/backend/src/main/java/com/nova/auth/AuthController.java) |
| POST | /api/v1/auth/register | có | có | có | [AuthController](../../../../apps/backend/src/main/java/com/nova/auth/AuthController.java) |
| POST | /api/v1/automations | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| POST | /api/v1/automations/{ruleId}/run | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| POST | /api/v1/conversations | có | có | có | [ConversationController](../../../../apps/backend/src/main/java/com/nova/conversation/ConversationController.java) |
| POST | /api/v1/conversations/{conversationId}/messages | có | — | có | [ConversationController](../../../../apps/backend/src/main/java/com/nova/conversation/ConversationController.java) |
| POST | /api/v1/conversations/{conversationId}/voice-turn | có | — | có | [ConversationController](../../../../apps/backend/src/main/java/com/nova/conversation/ConversationController.java) |
| POST | /api/v1/devices | có | có | có | [IotDeviceController](../../../../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java) |
| POST | /api/v1/devices/{deviceId}/commands | có | — | có | [IotDeviceController](../../../../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java) |
| POST | /api/v1/knowledge/documents | có | — | có | [KnowledgeController](../../../../apps/backend/src/main/java/com/nova/knowledge/KnowledgeController.java) |
| POST | /api/v1/knowledge/query | có | — | có | [KnowledgeController](../../../../apps/backend/src/main/java/com/nova/knowledge/KnowledgeController.java) |
| POST | /api/v1/learning/flashcards/decks/generate | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| POST | /api/v1/learning/flashcards/{cardId}/review | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| POST | /api/v1/learning/quizzes/generate | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| POST | /api/v1/learning/quizzes/{quizId}/submit | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| POST | /api/v1/learning/tutor/ask | có | — | có | [LearningPhase8Controller](../../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Controller.java) |
| POST | /api/v1/memory | có | — | có | [MemoryController](../../../../apps/backend/src/main/java/com/nova/memory/MemoryController.java) |
| POST | /api/v1/ota/releases | có | — | có | [OtaController](../../../../apps/backend/src/main/java/com/nova/ota/OtaController.java) |
| POST | /api/v1/ota/releases/{releaseId}/rollback | có | — | có | [OtaController](../../../../apps/backend/src/main/java/com/nova/ota/OtaController.java) |
| POST | /api/v1/pomodoro/sessions | có | — | có | [PomodoroController](../../../../apps/backend/src/main/java/com/nova/learning/PomodoroController.java) |
| POST | /api/v1/pomodoro/sessions/{sessionId}/pause | có | — | có | [PomodoroController](../../../../apps/backend/src/main/java/com/nova/learning/PomodoroController.java) |
| POST | /api/v1/pomodoro/sessions/{sessionId}/resume | có | — | có | [PomodoroController](../../../../apps/backend/src/main/java/com/nova/learning/PomodoroController.java) |
| POST | /api/v1/pomodoro/sessions/{sessionId}/stop | có | — | có | [PomodoroController](../../../../apps/backend/src/main/java/com/nova/learning/PomodoroController.java) |
| POST | /api/v1/reminders | có | — | có | [ReminderController](../../../../apps/backend/src/main/java/com/nova/learning/ReminderController.java) |
| POST | /api/v1/robots/pairing-tokens | có | có | có | [RobotController](../../../../apps/backend/src/main/java/com/nova/robot/RobotController.java) |
| POST | /api/v1/robots/provision | — | có | có | [RobotController](../../../../apps/backend/src/main/java/com/nova/robot/RobotController.java) |
| POST | /api/v1/robots/voice-turn | — | — | có | [RobotController](../../../../apps/backend/src/main/java/com/nova/robot/RobotController.java) |
| POST | /api/v1/rooms | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| POST | /api/v1/scenes | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| POST | /api/v1/scenes/{sceneId}/execute | có | — | có | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
| POST | /api/v1/vision/analyze | có | — | có | [VisionController](../../../../apps/backend/src/main/java/com/nova/vision/VisionController.java) |
| PUT | /api/v1/scenes/{sceneId} | có | — | — | [SmartHubController](../../../../apps/backend/src/main/java/com/nova/automation/SmartHubController.java) |
