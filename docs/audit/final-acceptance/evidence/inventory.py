"""Generate a source-only inventory, without reading .env or logs."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
JAVA = ROOT / "apps/backend/src/main/java/com/nova"
DB = ROOT / "apps/backend/src/main/resources/db/migration"
METHODS = re.compile(r'@(Get|Post|Put|Patch|Delete)Mapping\b(?:\(\s*(?:"([^"]*)"|\{\s*"([^"]*)"\s*\})\s*\))?')
PATH_LITERAL = re.compile(r"""['"\x60]((?:/api/v1)?/[A-Za-z][A-Za-z0-9_./?$\{\}-]*)['"\x60]""")


def canonical(path):
    path = re.sub(r"\$?\{[^}]+\}", "{}", path).split("?")[0].rstrip("/")
    return re.sub(r"/(?:[0-9a-fA-F-]{32,36}|dev-\d+|cmd-\d+)(?=/|$)", "/{}", path).removeprefix("/api/v1")


def path_source(directory, extension):
    paths = set()
    for file in directory.rglob(extension):
        text = file.read_text(encoding="utf-8")
        paths.update(canonical(match) for match in PATH_LITERAL.findall(text))
        for match in re.finditer(r'"/api/v1([^"]+)"\s*\+\s*\w+\s*\+\s*"([^"]+)"', text):
            paths.add(canonical(match[1] + "{}" + match[2]))
    return paths


routes = []
for source in sorted(JAVA.rglob("*.java")):
    text = source.read_text(encoding="utf-8")
    prefix = re.search(r'@RequestMapping\(\s*"([^"]+)"', text)
    if not prefix:
        continue
    for match in METHODS.finditer(text):
        verb, simple, array = match.groups()
        path = prefix[1] + (simple or array or "")
        routes.append((verb.upper(), path, source))
web = path_source(ROOT / "apps/web/src/lib", "*.ts") | path_source(ROOT / "apps/web/src/api", "*.ts")
mobile = path_source(ROOT / "apps/mobile/lib", "*.dart")
tests = path_source(ROOT / "apps/backend/src/test", "*.java")
tables = sorted({match for source in DB.glob("V*.sql") for match in re.findall(
    r"CREATE TABLE (?:IF NOT EXISTS )?core\.(\w+)", source.read_text(encoding="utf-8"), re.I)})
packages = sorted(p.name for p in JAVA.iterdir() if p.is_dir() and any(p.rglob("*.java")))
print("# Kiểm kê theo mã Java và migration\n")
print(f"- {len(routes)} khai báo REST theo method + path có prefix tĩnh, không tính Actuator, WS hoặc Spring error mapping.")
print(f"- {len(packages)} package cấp một có Java source. " + ", ".join(packages) + ".")
print(f"- {len(list(DB.glob('V*.sql')))} Flyway migrations, {len(tables)} bảng nghiệp vụ core khai báo. "
      + ", ".join(tables) + ". Không tính bảng metadata Flyway/Alembic.")
print("- Các cột W/M/T là đối sánh path tĩnh từ Web client, Mobile source và Java test. "
      "Dấu — nghĩa là phép dò không tìm thấy đường dẫn, có thể có ghép chuỗi hoặc coverage gián tiếp. "
      "Dấu có cũng chưa xác nhận đúng method, nhánh, hay assertion. Đây là danh sách cần rà tiếp, không phải coverage metric.\n")
print("| Method | Path | Web | Mobile | Test Java | Controller |")
print("| --- | --- | --- | --- | --- | --- |")
for verb, path, source in sorted(routes):
    key = canonical(path)
    flags = ["có" if key in group else "—" for group in (web, mobile, tests)]
    link = "../../../../" + source.relative_to(ROOT).as_posix()
    print(f"| {verb} | {path} | {' | '.join(flags)} | [{source.stem}]({link}) |")
