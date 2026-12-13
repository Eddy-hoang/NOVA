"""Load all known Web routes from the production bundle using synthetic API inputs."""
import re
from pathlib import Path
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from urllib.parse import urlsplit

from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[4]
dist = root / "apps/web/dist"
routes = [
    "/", "/login", "/register", "/app", "/app/robots", "/app/chat", "/app/iot",
    "/app/smart-home", "/app/automations", "/app/reminders", "/app/study",
    "/app/knowledge", "/app/learning", "/app/digital-twin", "/app/settings",
]


class Spa(SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path.split("?")[0] in routes:
            self.path = "/index.html"
        super().do_GET()

    def log_message(self, *args):
        pass


def fixture(route):
    path = urlsplit(route.request.url).path
    payload = {"items": [], "totalItems": 0, "totalPages": 0, "page": 0, "size": 20}
    if path == "/api/v1/auth/refresh":
        payload = {"accessToken": "fixture", "refreshToken": "fixture"}
    elif path == "/api/v1/users/me":
        payload = {"id": "fixture", "displayName": "NOVA Audit", "email": "audit@example.invalid", "roles": ["USER"]}
    elif path.endswith("/health"):
        payload = {"status": "UP"}
    elif path.endswith("/learning/analytics"):
        payload = {"totalDocuments": 0, "totalIndexedChunks": 0, "totalQuizzes": 0,
                   "totalQuizAttempts": 0, "totalFlashcards": 0, "totalFlashcardReviews": 0,
                   "totalPomodoroSessions": 0, "totalFocusMinutes": 0,
                   "quizAccuracyPct": 0, "recentQuizAttempts": [], "recentStudyDays": []}
    route.fulfill(status=200, json=payload)


with ThreadingHTTPServer(("127.0.0.1", 0), partial(Spa, directory=str(dist))) as server, sync_playwright() as playwright:
    Thread(target=server.serve_forever, daemon=True).start()
    browser = playwright.chromium.launch(
        executable_path="C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe",
        args=["--use-angle=swiftshader", "--enable-unsafe-swiftshader"],
        chromium_sandbox=True,
    )
    failures = []
    for path in routes:
        page = browser.new_page()
        page.route("**/api/v1/**", fixture)
        if path.startswith("/app"):
            page.add_init_script("sessionStorage.setItem('nova.studio.refreshToken','fixture')")
        errors = []
        page.on("pageerror", errors.append)
        try:
            page.goto(f"http://127.0.0.1:{server.server_port}{path}", timeout=30000)
            marker = {
                "/login": "Sign in to NOVA Studio",
                "/register": "Create NOVA Workspace",
            }.get(path)
            visible = page.get_by_text(marker, exact=True).first if marker else page.locator("h1").first
            visible.wait_for(state="visible", timeout=12000)
            page.wait_for_timeout(400)
            heading = re.sub(r"\s+", " ", visible.inner_text()).strip()
            if urlsplit(page.url).path != path or errors:
                raise RuntimeError("redirect or page error")
            print(f"PASS {path} — {heading}")
        except Exception:
            failures.append(path)
            print(f"UNVERIFIED {path} — heading, fixture shape or navigation issue")
        finally:
            page.close()
    browser.close()
    server.shutdown()
    print(f"Route render: {len(routes) - len(failures)}/{len(routes)} visible headings.")
    raise SystemExit(int(bool(failures)))
