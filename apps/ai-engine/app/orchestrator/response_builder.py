"""Synthesizes truthful final user responses strictly from Java-executed tool outcomes."""

from __future__ import annotations

from app.schemas.orchestrator import ExecutedToolResultItem


def build_honest_final_reply(
    *,
    assistant_draft_text: str,
    tool_results: list[ExecutedToolResultItem],
) -> tuple[str, str]:
    if not tool_results:
        return assistant_draft_text, "SPEAKING"

    parts: list[str] = []
    emotion = "SPEAKING"

    for item in tool_results:
        if item.outcome == "ACKNOWLEDGED":
            if item.toolName == "iot.set_power":
                power = (item.data or {}).get("power")
                state_label = "bật" if power == "ON" or power is True else "tắt"
                name = (item.data or {}).get("deviceName", "thiết bị")
                parts.append(f"Mình đã {state_label} {name} thành công (đã nhận ACK).")
            elif item.toolName == "iot.list_devices":
                count = (item.data or {}).get("count", 0)
                names = (item.data or {}).get("names", [])
                parts.append(
                    f"Bạn hiện có {count} thiết bị: {', '.join(names)}."
                    if names
                    else "Hiện bạn chưa có thiết bị IoT nào."
                )
            elif item.toolName == "iot.get_device_status":
                name = (item.data or {}).get("deviceName", "thiết bị")
                conn = (item.data or {}).get("connectivityStatus", "UNKNOWN")
                parts.append(f"Trạng thái {name}: {conn}.")
            elif item.toolName == "robot.set_volume":
                vol = (item.data or {}).get("volume")
                parts.append(f"Đã chỉnh âm lượng robot thành {vol}%.")
            elif item.toolName == "robot.set_brightness":
                bri = (item.data or {}).get("brightness")
                parts.append(f"Đã chỉnh độ sáng robot thành {bri}%.")
            elif item.toolName == "robot.get_status":
                st = (item.data or {}).get("status", "UNKNOWN")
                parts.append(f"Trạng thái robot hiện tại: {st}.")
            elif item.toolName == "scene.execute":
                scene_name = (item.data or {}).get("sceneName", "ngữ cảnh")
                scene_status = (item.data or {}).get("sceneStatus", "SUCCESS")
                ok_cnt = (item.data or {}).get("succeededCount", 0)
                fail_cnt = (item.data or {}).get("failedCount", 0)
                if scene_status == "PARTIAL_FAILURE":
                    parts.append(
                        f"Đã chạy ngữ cảnh {scene_name} với một phần thành công ({ok_cnt} thành công, {fail_cnt} thất bại)."
                    )
                else:
                    parts.append(f"Đã kích hoạt ngữ cảnh {scene_name} thành công ({ok_cnt} lệnh).")
            elif item.toolName == "reminder.create":
                title = (item.data or {}).get("title", "nhắc nhở")
                parts.append(f"Đã tạo lời nhắc: {title}.")
            elif item.toolName == "learning.start_pomodoro":
                mins = (item.data or {}).get("focusMinutes", 25)
                topic = (item.data or {}).get("topic", "Focus Session")
                parts.append(f"Đã bắt đầu phiên Pomodoro {mins} phút ({topic}).")
            elif item.toolName == "learning.stop_pomodoro":
                status = (item.data or {}).get("status", "COMPLETED")
                secs = (item.data or {}).get("completedFocusSeconds", 0)
                parts.append(f"Đã dừng phiên Pomodoro ({status}, {secs} giây tập trung).")
            else:
                parts.append(item.detail or f"Đã thực thi {item.toolName}.")
        elif item.outcome == "PENDING_ACK":
            parts.append(f"Đã gửi lệnh {item.toolName}, thiết bị chưa phản hồi ACK kịp thời (đang chờ xác nhận).")
            emotion = "IDLE"
        elif item.outcome == "TIMEOUT":
            parts.append(f"Lệnh {item.toolName} bị quá hạn chờ ACK từ thiết bị.")
            emotion = "ERROR"
        elif item.outcome == "DENIED":
            parts.append(f"Yêu cầu {item.toolName} đã bị từ chối bởi chính sách bảo mật ({item.detail or 'không có quyền'}).")
            emotion = "IDLE"
        else:
            parts.append(f"Không thể hoàn tất {item.toolName}: {item.detail or 'lỗi thực thi'}.")
            emotion = "ERROR"

    return " ".join(parts), emotion
