# ADR-008: Kiến trúc Giao tiếp Giọng nói Hai Giai đoạn (Phase A PTT MVP → Phase B Streaming)

## Status
Accepted (2026-12-01)

## Context
Xây dựng hệ thống thoại thời gian thực full-duplex trên vi điều khiển ESP32-S3 ngay từ đầu (VAD, Wake Word, Opus, ngắt lời, Acoustic Echo Cancellation) có độ rủi ro cực cao về RAM, CPU và lỗi đồng bộ mạng.

## Decision
Chia giao tiếp âm thanh thành 2 pha bắt buộc:
- **Phase A (Voice MVP):** Push-to-Talk (PTT), bán song công (half-duplex), audio PCM 16kHz 16-bit mono đóng gói theo phiên qua WSS, vòng đời tin cậy STT → LLM → Tool Execution → TTS.
- **Phase B (Real-time Voice AI):** Chỉ triển khai sau khi Phase A hoàn thiện và đo benchmark — bổ sung streaming liên tục, VAD, Wake Word, Opus, interruption/barge-in, backpressure và đánh giá AEC nếu phần cứng đủ năng lực.

## Alternatives
1. **Triển khai full-duplex Opus + AEC ngay từ Phase 1:** Rất dễ kẹt phần cứng/firmware và không kịp ra mắt MVP.

## Rationale
Giảm thiểu rủi ro kỹ thuật trên ESP32-S3, cho phép kiểm thử toàn bộ luồng AI và IoT từ đầu đến cuối sớm nhất có thể.

## Consequences
- **Tích cực:** Rút ngắn thời gian đạt Voice MVP; tách biệt được lỗi AI/Backend với lỗi DSP âm thanh trên chip.
- **Tiêu cực:** Trải nghiệm Phase A yêu cầu bấm nút nói trước khi có Wake Word ở Phase B.

## References
- [WebSocket, MQTT & Audio Protocol](../03-contracts/websocket-mqtt-protocol.md)
