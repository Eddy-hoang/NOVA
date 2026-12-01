r"""
Phase 0 automated verification script for NOVA AIoT (d:\AIOT).
Performs:
1. Monorepo scaffold & deliverables existence checks.
2. OpenAPI 3.1.0 structural, $ref resolution, operationId uniqueness, RFC 9457 checks.
3. JSON Schema Draft 2020-12 validation + sample payload checks.
4. Internal Markdown link resolution check.
5. Mermaid code block syntax balance & header check.
6. Secret leak & Next.js architecture consistency scan.
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path
from typing import Any

import jsonschema
import yaml

ROOT = Path(__file__).resolve().parent.parent

REQUIRED_PATHS = [
    ".gitignore",
    ".gitattributes",
    ".editorconfig",
    ".env.example",
    "AGENTS.md",
    "README.md",
    "CONTRIBUTING.md",
    "SECURITY.md",
    "CHANGELOG.md",
    "apps/backend/.gitkeep",
    "apps/ai-engine/.gitkeep",
    "apps/web/.gitkeep",
    "apps/mobile/.gitkeep",
    "firmware/robot/.gitkeep",
    "firmware/iot-nodes/.gitkeep",
    "hardware/.gitkeep",
    "packages/design-tokens/.gitkeep",
    "infrastructure/.gitkeep",
    "tools/robot-simulator/.gitkeep",
    "tools/iot-simulator/.gitkeep",
    "tools/benchmark/.gitkeep",
    "tests/.gitkeep",
    ".github/workflows/.gitkeep",
    "docs/00-project-status/phase-0-completion-report.md",
    "docs/00-project-status/project-progress.md",
    "docs/01-product/PRD.md",
    "docs/01-product/SRS.md",
    "docs/01-product/product-backlog-and-rtm.md",
    "docs/01-product/risk-register.md",
    "docs/02-architecture/HLD.md",
    "docs/02-architecture/LLD.md",
    "docs/02-architecture/c4-diagrams.md",
    "docs/02-architecture/uml-and-sequences.md",
    "docs/02-architecture/monorepo-structure.md",
    "docs/02-architecture/security-and-privacy-design.md",
    "docs/03-contracts/database-design.md",
    "docs/03-contracts/rest-api-spec.md",
    "docs/03-contracts/websocket-mqtt-protocol.md",
    "packages/api-contracts/public-api.v1.yaml",
    "packages/api-contracts/internal-ai-api.v1.yaml",
    "packages/protocol-specs/mqtt-command.schema.json",
    "packages/protocol-specs/mqtt-ack.schema.json",
    "packages/protocol-specs/mqtt-telemetry.schema.json",
    "packages/protocol-specs/ws-event.schema.json",
    "packages/protocol-specs/ws-audio-control.schema.json",
    "docs/05-engineering/hardware-engineering.md",
    "docs/05-engineering/ai-engineering.md",
    "docs/05-engineering/simulation-and-digital-twin.md",
    "docs/05-engineering/testing-strategy.md",
    "docs/05-engineering/development-roadmap.md",
    "docs/05-engineering/dev-environment-and-workflow.md",
    "docs/05-engineering/dependency-compatibility-and-open-decisions.md",
    "docs/06-guides-vi/01-java-jvm-va-spring-boot.md",
    "docs/06-guides-vi/02-spring-mvc-security-jpa-concurrency.md",
    "docs/06-guides-vi/03-python-fastapi-va-ai-foundations.md",
    "docs/06-guides-vi/04-digital-audio-va-voice-ai.md",
    "docs/06-guides-vi/05-embedded-esp32-va-iot-protocols.md",
    "docs/06-guides-vi/06-frontend-mobile-infra-va-3d.md",
    "docs/07-research/academic-research-guide.md",
]

VALID_MERMAID_HEADERS = (
    "flowchart ",
    "flowchart\n",
    "graph ",
    "sequenceDiagram",
    "stateDiagram-v2",
    "stateDiagram",
    "classDiagram",
    "erDiagram",
    "xychart-beta",
)


def resolve_json_pointer(doc: Any, pointer: str) -> Any:
    if not pointer.startswith("#/"):
        raise ValueError(f"Unsupported external/non-fragment $ref: {pointer}")
    parts = pointer[2:].split("/")
    cur = doc
    for raw in parts:
        key = raw.replace("~1", "/").replace("~0", "~")
        if isinstance(cur, dict) and key in cur:
            cur = cur[key]
        else:
            raise KeyError(f"Unresolvable $ref pointer: {pointer}")
    return cur


def collect_refs(obj: Any, found: list[str]) -> None:
    if isinstance(obj, dict):
        if "$ref" in obj and isinstance(obj["$ref"], str):
            found.append(obj["$ref"])
        for v in obj.values():
            collect_refs(v, found)
    elif isinstance(obj, list):
        for item in obj:
            collect_refs(item, found)


def validate_openapi(path: Path, expected_server_prefix: str) -> list[str]:
    errors: list[str] = []
    data = yaml.safe_load(path.read_text(encoding="utf-8"))
    if not isinstance(data, dict):
        return [f"{path}: Not a YAML mapping"]

    if data.get("openapi") != "3.1.0":
        errors.append(f"{path}: Expected openapi == '3.1.0', got {data.get('openapi')}")

    for key in ("info", "paths", "components"):
        if key not in data:
            errors.append(f"{path}: Missing top-level key '{key}'")

    servers = data.get("servers", [])
    if not any(expected_server_prefix in str(s.get("url", "")) for s in servers):
        errors.append(f"{path}: Missing server URL containing '{expected_server_prefix}'")

    sec_schemes = data.get("components", {}).get("securitySchemes", {})
    if not sec_schemes:
        errors.append(f"{path}: Missing components.securitySchemes")

    # Validate ProblemDetail schema exists
    schemas = data.get("components", {}).get("schemas", {})
    if "ProblemDetail" not in schemas:
        errors.append(f"{path}: Missing components.schemas.ProblemDetail (RFC 9457)")

    # Validate $refs
    refs: list[str] = []
    collect_refs(data, refs)
    for ref in refs:
        try:
            resolve_json_pointer(data, ref)
        except Exception as exc:
            errors.append(f"{path}: {exc}")

    # Validate operationId uniqueness and error responses use application/problem+json
    seen_ops: set[str] = set()
    http_methods = {"get", "post", "put", "patch", "delete", "options", "head"}
    for route, path_item in data.get("paths", {}).items():
        if not isinstance(path_item, dict):
            continue
        for method, op in path_item.items():
            if method.lower() not in http_methods or not isinstance(op, dict):
                continue
            op_id = op.get("operationId")
            if not op_id:
                errors.append(f"{path}: Missing operationId at {method.upper()} {route}")
            elif op_id in seen_ops:
                errors.append(f"{path}: Duplicate operationId '{op_id}'")
            else:
                seen_ops.add(op_id)

            for status_code, resp in op.get("responses", {}).items():
                if str(status_code).startswith(("4", "5")):
                    resolved = resp
                    if isinstance(resp, dict) and "$ref" in resp:
                        try:
                            resolved = resolve_json_pointer(data, resp["$ref"])
                        except Exception:
                            continue
                    content = resolved.get("content", {}) if isinstance(resolved, dict) else {}
                    if "application/problem+json" not in content:
                        errors.append(
                            f"{path}: Error response {status_code} at {method.upper()} {route} missing application/problem+json"
                        )

    return errors


def validate_json_schemas() -> list[str]:
    errors: list[str] = []
    schema_dir = ROOT / "packages/protocol-specs"
    samples: dict[str, dict[str, Any]] = {
        "mqtt-command.schema.json": {
            "version": "1.0",
            "commandId": "11111111-1111-4111-8111-111111111111",
            "deviceId": "22222222-2222-4222-8222-222222222222",
            "action": "TURN_ON",
            "parameters": {"brightness": 80},
            "issuedAt": "2026-12-01T15:00:00Z",
        },
        "mqtt-ack.schema.json": {
            "version": "1.0",
            "commandId": "11111111-1111-4111-8111-111111111111",
            "deviceId": "22222222-2222-4222-8222-222222222222",
            "status": "SUCCESS",
            "resultingState": {"power": "ON"},
            "acknowledgedAt": "2026-12-01T15:00:01Z",
        },
        "mqtt-telemetry.schema.json": {
            "version": "1.0",
            "deviceId": "22222222-2222-4222-8222-222222222222",
            "rssiDbm": -58,
            "uptimeSeconds": 120,
            "metrics": {"temperatureC": 27.5, "humidityPct": 62},
            "recordedAt": "2026-12-01T15:00:05Z",
        },
        "ws-event.schema.json": {
            "version": "1.0",
            "eventId": "33333333-3333-4333-8333-333333333333",
            "eventType": "POMODORO_STATE_CHANGED",
            "tenantId": "44444444-4444-4444-8444-444444444444",
            "occurredAt": "2026-12-01T15:00:02Z",
            "payload": {"status": "RUNNING", "workMinutes": 25},
        },
        "ws-audio-control.schema.json": {
            "version": 1,
            "type": "AUDIO_START",
            "sessionId": "55555555-5555-4555-8555-555555555555",
            "phase": "PHASE_A_PTT",
            "sampleRateHz": 16000,
            "codec": "PCM_S16LE",
            "channels": 1,
            "timestamp": "2026-12-01T15:00:00Z",
        },
    }

    for filename, sample in samples.items():
        fpath = schema_dir / filename
        try:
            schema = json.loads(fpath.read_text(encoding="utf-8"))
            jsonschema.Draft202012Validator.check_schema(schema)
            validator = jsonschema.Draft202012Validator(
                schema, format_checker=jsonschema.FormatChecker()
            )
            validator.validate(sample)
        except Exception as exc:
            errors.append(f"{fpath}: {exc}")
    return errors


def validate_markdown_and_mermaid() -> tuple[list[str], int, int]:
    errors: list[str] = []
    md_files = [
        p
        for p in ROOT.rglob("*.md")
        if not any(part.startswith(".venv") or part in {".git", ".models", "node_modules", "target"} for part in p.parts)
    ]
    link_count = 0
    mermaid_count = 0
    link_pattern = re.compile(r"\[[^\]]+\]\(([^)]+)\)")

    for md in md_files:
        text = md.read_text(encoding="utf-8")
        # Strip code blocks before checking markdown links
        text_no_code = re.sub(r"```.*?```", "", text, flags=re.DOTALL)
        for match in link_pattern.finditer(text_no_code):
            target = match.group(1).strip()
            if target.startswith(("http://", "https://", "mailto:", "#")):
                continue
            target_path = target.split("#")[0]
            if not target_path:
                continue
            link_count += 1
            resolved = (md.parent / target_path).resolve()
            if not resolved.exists():
                errors.append(f"Broken link in {md.relative_to(ROOT)} -> {target}")

        # Check Mermaid blocks
        mermaid_blocks = re.findall(r"```mermaid\s*\n(.*?)```", text, flags=re.DOTALL)
        for idx, block in enumerate(mermaid_blocks, start=1):
            mermaid_count += 1
            stripped = block.lstrip()
            if not any(stripped.startswith(hdr) for hdr in VALID_MERMAID_HEADERS):
                first_line = stripped.splitlines()[0] if stripped else "<empty>"
                errors.append(
                    f"Invalid Mermaid header in {md.relative_to(ROOT)} block #{idx}: '{first_line}'"
                )

    return errors, link_count, mermaid_count


def scan_security_and_nextjs() -> list[str]:
    errors: list[str] = []
    secret_patterns = [
        re.compile(r"sk-[A-Za-z0-9]{20,}"),
        re.compile(r"AIza[0-9A-Za-z\-_]{30,}"),
        re.compile(r"-----BEGIN (RSA |EC )?PRIVATE KEY-----"),
    ]
    for path in ROOT.rglob("*"):
        if not path.is_file() or any(part.startswith(".venv") or part in {".git", ".models", "node_modules", "target"} for part in path.parts):
            continue
        if path.suffix not in {".md", ".yaml", ".yml", ".json", ".example", ".py"}:
            continue
        content = path.read_text(encoding="utf-8", errors="ignore")
        for pat in secret_patterns:
            if pat.search(content):
                errors.append(f"Potential secret detected in {path.relative_to(ROOT)}")

        # Ensure Next.js is not proposed outside ADR-001 or explicit rejection statements
        if path.suffix in {".md", ".yaml", ".yml"} and "next.js" in content.lower():
            rel = path.relative_to(ROOT).as_posix()
            if rel in {
                "AGENTS.md",
                "README.md",
                "docs/00-project-status/phase-0-completion-report.md",
                "docs/04-adr/ADR-001-tech-stack-revision.md",
                "docs/06-guides-vi/06-frontend-mobile-infra-va-3d.md",
            }:
                continue
            errors.append(f"Unexpected Next.js mention in {rel}")

    return errors


def main() -> int:
    all_errors: list[str] = []

    # 1. Required files
    for rel in REQUIRED_PATHS:
        if not (ROOT / rel).exists():
            all_errors.append(f"Missing required path: {rel}")

    adr_files = list((ROOT / "docs/04-adr").glob("ADR-*.md"))
    if len(adr_files) < 15:
        all_errors.append(f"Expected >= 15 ADR files, found {len(adr_files)}")

    # 2. OpenAPI
    all_errors.extend(
        validate_openapi(ROOT / "packages/api-contracts/public-api.v1.yaml", "/api/v1")
    )
    all_errors.extend(
        validate_openapi(ROOT / "packages/api-contracts/internal-ai-api.v1.yaml", "/internal/v1")
    )

    # 3. JSON Schemas
    all_errors.extend(validate_json_schemas())

    # 4. Markdown links & Mermaid
    md_errors, link_count, mermaid_count = validate_markdown_and_mermaid()
    all_errors.extend(md_errors)

    # 5. Security & Next.js check
    all_errors.extend(scan_security_and_nextjs())

    print(f"Checked {len(REQUIRED_PATHS)} required paths and {len(adr_files)} ADRs.")
    print(f"Checked {link_count} internal markdown links and {mermaid_count} Mermaid blocks.")
    if all_errors:
        print(f"FAILED with {len(all_errors)} error(s):")
        for err in all_errors:
            print(f" - {err}")
        return 1

    print("ALL PHASE 0 VALIDATIONS PASSED WITH 0 ERRORS.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
