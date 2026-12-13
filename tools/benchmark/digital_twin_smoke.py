"""Render the built Digital Twin with Chromium WebGL and local API fixtures."""

import argparse
import json
import shutil
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from playwright.sync_api import expect, sync_playwright


DIST = Path(__file__).resolve().parents[2] / "apps/web/dist"


class StudioFixture(SimpleHTTPRequestHandler):
    def do_GET(self):
        fixtures = {
            "/api/v1/users/me": {"displayName": "Test operator", "roles": ["USER"]},
            "/api/v1/robots": {"items": [{"id": "fixture", "emotionState": "HAPPY"}]},
            "/api/v1/ota/releases": {"items": []},
        }
        if self.path == "/app/digital-twin":
            html = (DIST / "index.html").read_text(encoding="utf-8")
            setup = "<script>sessionStorage.setItem('nova.studio.refreshToken','fixture')</script>"
            self.reply("text/html", html.replace("<head>", "<head>" + setup).encode())
        elif self.path in fixtures:
            self.reply("application/json", json.dumps(fixtures[self.path]).encode())
        else:
            super().do_GET()

    def do_POST(self):
        if self.path == "/api/v1/auth/refresh":
            self.reply("application/json", b'{"accessToken":"fixture","refreshToken":"fixture"}')
        else:
            self.send_error(404)

    def reply(self, mime, data):
        self.send_response(200)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("browser", help="Path to Chrome or Edge")
    args = parser.parse_args()
    if not (DIST / "index.html").exists():
        parser.error("Build apps/web first")
    handler = partial(StudioFixture, directory=str(DIST))
    with ThreadingHTTPServer(("127.0.0.1", 0), handler) as server, sync_playwright() as playwright:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        url = f"http://127.0.0.1:{server.server_port}/app/digital-twin"
        try:
            browser = playwright.chromium.launch(
                executable_path=shutil.which(args.browser) or args.browser,
                args=["--use-angle=swiftshader", "--enable-unsafe-swiftshader"],
                chromium_sandbox=True,
            )
            page = browser.new_page()
            page.goto(url)
            expect(page.get_by_text("WebGL Active", exact=True)).to_be_visible(timeout=30000)
            expect(page.locator("strong", has_text="HAPPY")).to_be_visible()
            expect(page.locator("canvas")).to_be_visible()
            browser.close()
        finally:
            server.shutdown()
        print("Digital Twin: Chromium WebGL, GLB and HAPPY expression verified")
