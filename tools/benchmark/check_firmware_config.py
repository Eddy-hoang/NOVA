"""Check the effective ESP-IDF configuration before accepting an OTA candidate."""

import json
from pathlib import Path
import sys


def validate(config):
    required = {
        "IDF_TARGET": "esp32s3",
        "BOOTLOADER_APP_ROLLBACK_ENABLE": True,
        "MBEDTLS_CERTIFICATE_BUNDLE": True,
        "ESP_TLS_INSECURE": False,
        "ESP_TLS_SKIP_SERVER_CERT_VERIFY": False,
        "NOVA_LCD_ENABLE_ST7789": False,
        "NOVA_CAMERA_VERIFIED": False,
        "NOVA_PTT_GPIO_VERIFIED": False,
    }
    for key, expected in required.items():
        # ESP-IDF omits options whose parent feature is disabled.
        if config.get(key, False) != expected:
            raise ValueError(f"Expected CONFIG_{key}={expected}")


if __name__ == "__main__":
    validate(json.loads(Path(sys.argv[1]).read_text(encoding="utf-8")))
    print("ESP32-S3 rollback, CA verification and peripheral guards verified")
