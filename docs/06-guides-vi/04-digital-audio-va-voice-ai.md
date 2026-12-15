# Giáo trình 04: Digital Audio, STT, TTS, VAD, Wake Word & Codec Opus

> **Trạng thái áp dụng trong NOVA:** Giải thích nền tảng cho Voice Phase A (Push-to-Talk MVP) và Phase B (Streaming) trong [Audio Protocol Spec](../03-contracts/websocket-mqtt-protocol.md).

**Thực hành** · [Lần theo STT và TTS trong mã nguồn](08-ai-va-du-lieu.md) · [Bản đồ dự án](../README.md)

---

## 1. Digital Audio (Âm thanh Số)
Âm thanh ngoài đời thực là sóng áp suất liên tục (analog). Để ESP32-S3 xử lý và gửi qua mạng, nó phải được số hóa theo 3 thông số cốt lõi:
1. **Sample Rate (Tần số lấy mẫu):** Số lần đo biên độ âm thanh trong 1 giây. Chuẩn thoại AI phổ biến là **16.000 Hz (16 kHz)** — đủ bắt toàn bộ dải tần giọng nói con người (~300 Hz – 3.4 kHz, mở rộng tới 8 kHz theo định lý Nyquist).
2. **Bit Depth / PCM Format:** Độ phân giải mỗi mẫu đo. NOVA dự kiến dùng **16-bit Signed Little-Endian (`PCM_S16LE`)** (giá trị từ -32768 đến +32767).
3. **Channels (Kênh):** **1 kênh (Mono)** cho micro robot để tiết kiệm băng thông gấp đôi so với Stereo.
- *Tính toán băng thông PCM thô:* `16.000 mẫu/s × 2 bytes/mẫu × 1 kênh = 32.000 bytes/giây` (~256 kbps). Một gói 20ms chứa `640 bytes`.

---

## 2. Pipeline Giọng nói (Voice AI Pipeline)

```mermaid
flowchart LR
    Mic["Micro I2S (PCM 16kHz)"] -->|"Phase A: Nút PTT<br/>Phase B: Wake Word + VAD"| Enc["Phase A: Raw PCM<br/>Phase B: Opus Codec"]
    Enc -->|"WSS Binary Frames"| STT["STT (Speech-to-Text)<br/>Whisper / Cloud STT"]
    STT -->|"Văn bản"| LLM["LLM + Java Tool Exec"]
    LLM -->|"Câu trả lời thật"| TTS["TTS (Text-to-Speech)<br/>Cloud TTS / Piper"]
    TTS -->|"Audio 16kHz"| Spk["Loa I2S trên Robot"]
```

- **STT (Speech-to-Text):** Chuyển sóng âm thành văn bản (ví dụ `faster-whisper` dựa trên kiến trúc Encoder-Decoder Transformer của OpenAI Whisper).
- **TTS (Text-to-Speech):** Tổng hợp văn bản thành giọng nói tự nhiên phát ra loa.
- **VAD (Voice Activity Detection — Phase B):** Thuật toán nhẹ (ví dụ Silero VAD) phát hiện đoạn nào có tiếng người nói và đoạn nào im lặng, tránh gửi khoảng lặng lên server làm tốn CPU/tiền API.
- **Wake Word (Từ đánh thức — Phase B):** Mô hình cực nhỏ chạy ngay trên ESP32-S3 (ví dụ ESP-SR / WakeNet hoặc MicroWakeWord) luôn lắng nghe từ khóa *"NOVA ơi"* offline trước khi mở luồng streaming lên server.
- **Opus Codec (Phase B):** Chuẩn nén âm thanh độ trễ cực thấp (20ms/frame), nén 256 kbps PCM thô xuống chỉ còn ~16–24 kbps mà vẫn giữ rõ giọng nói cho STT, giúp truyền qua Wi-Fi ổn định hơn rất nhiều.

---

## 3. Vì sao NOVA chia Voice thành Phase A và Phase B?
Triển khai ngay Phase B (VAD + Wake Word + Opus + Barge-in + Acoustic Echo Cancellation để loa không dội ngược vào micro) trên vi điều khiển ESP32-S3 rất dễ gặp tràn RAM, rớt khung âm thanh và lỗi đồng bộ. **Phase A (Push-to-Talk bán song công)** giúp kiểm chứng toàn bộ luồng AI và IoT nhanh gọn trước khi tối ưu DSP ở Phase B.

---

## 4. Lỗi thường gặp & Nguồn tham khảo
- **Lỗi thường gặp:** Nhầm lẫn Endianness hoặc sai Sample Rate (thu 16kHz nhưng cấu hình server đọc 48kHz) khiến giọng nói bị méo như tiếng chipmunk và STT nhận sai hoàn toàn.
- **Nguồn tham khảo:** [Opus Codec Specification (RFC 6716)](https://datatracker.ietf.org/doc/html/rfc6716), [ESP-ADF / ESP-SR Docs](https://docs.espressif.com/projects/esp-sr/en/latest/esp32s3/).
