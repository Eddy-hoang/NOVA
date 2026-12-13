import hashlib

import pytest

from check_firmware_image import verify
from check_firmware_config import validate


def test_rejects_stale_sdkconfig():
    settings = {"IDF_TARGET": "esp32s3", "MBEDTLS_CERTIFICATE_BUNDLE": True}
    with pytest.raises(ValueError, match="ROLLBACK"):
        validate(settings)
    settings["BOOTLOADER_APP_ROLLBACK_ENABLE"] = True
    validate(settings)
    for flag in ("ESP_TLS_INSECURE", "NOVA_CAMERA_VERIFIED", "NOVA_PTT_GPIO_VERIFIED"):
        with pytest.raises(ValueError, match=flag):
            validate({**settings, flag: True})


def test_candidate_integrity(tmp_path):
    image = tmp_path / "candidate.bin"
    image.write_bytes(b"example")
    manifest = {"sha256": hashlib.sha256(b"example").hexdigest(), "binarySizeBytes": 7}
    assert verify(image, manifest)["freeSlotBytes"] == 0x400000 - 7
    image.write_bytes(b"changed")
    with pytest.raises(ValueError, match="SHA-256"):
        verify(image, manifest)
    image.write_bytes(b"short")
    with pytest.raises(ValueError, match="size"):
        verify(image, manifest)
