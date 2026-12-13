"""Check a local OTA candidate against a staged manifest without contacting a device."""

import argparse
import csv
import hashlib
import json
from pathlib import Path


PARTITIONS = Path(__file__).resolve().parents[2] / "firmware/robot/partitions.csv"


def verify(image: Path, manifest: dict) -> dict:
    with PARTITIONS.open(encoding="utf-8") as table:
        slots = {
            row[2].strip(): int(row[4], 0)
            for row in csv.reader(line for line in table if not line.startswith("#"))
            if row and row[1].strip() == "app"
        }
    capacity = min(slots["ota_0"], slots["ota_1"])
    with image.open("rb") as file:
        data = file.read(capacity + 1)
    if not 0 < len(data) <= capacity or len(data) != manifest["binarySizeBytes"]:
        raise ValueError("Firmware size differs from the manifest or exceeds the OTA slot")
    digest = hashlib.sha256(data).hexdigest()
    if digest != manifest["sha256"].lower():
        raise ValueError("Firmware SHA-256 differs from the manifest")
    return {"binarySizeBytes": len(data), "sha256": digest, "freeSlotBytes": capacity - len(data)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image", type=Path)
    parser.add_argument("manifest", type=Path)
    args = parser.parse_args()
    try:
        print(json.dumps(verify(args.image, json.loads(args.manifest.read_text(encoding="utf-8")))))
    except (OSError, ValueError, KeyError, AttributeError) as error:
        parser.exit(1, f"{error}\n")
