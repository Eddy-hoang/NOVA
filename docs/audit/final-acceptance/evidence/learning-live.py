"""Exercise Learning against a caller-supplied loopback NOVA test stack.

Creates two fresh test workspaces with synthetic data. Sends no device commands.
"""
import json
from http.client import RemoteDisconnected
import secrets
import sys
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import Request, urlopen

base = sys.argv[1].rstrip("/")
assert urlsplit(base).hostname == "127.0.0.1", "Run against a local audit stack only"


def call(method, path, body=None, token=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = Request(base + path, data=json.dumps(body).encode() if body is not None else None,
                      headers=headers, method=method)
    try:
        with urlopen(request, timeout=8) as response:
            status, data = response.status, response.read()
    except HTTPError as error:
        status, data = error.code, error.read()
    if status != expected:
        raise RuntimeError(f"{method} {path.split('/')[1]} returned HTTP {status}; expected {expected}")
    return json.loads(data) if data else None


for _ in range(40):
    try:
        call("GET", "/health")
        break
    except (URLError, RuntimeError, TimeoutError, RemoteDisconnected):
        time.sleep(2)
else:
    raise RuntimeError("Local audit backend did not become ready")


def create_workspace():
    return call("POST", "/auth/register", {
        "email": f"audit-{secrets.token_hex(7)}@example.invalid",
        "password": secrets.token_hex(16) + "Aa9!", "displayName": "NOVA audit",
    }, expected=201)["accessToken"]


owner, other = create_workspace(), create_workspace()
doc = call("POST", "/knowledge/documents", {
    "title": "NOVA audit chlorophyll", "content": "Chlorophyll in plants absorbs light for photosynthesis.",
    "sourceType": "TEXT",
}, owner, expected=201)
assert doc["chunkCount"] >= 1
assert any(item["id"] == doc["id"] for item in call("GET", "/knowledge/documents", token=owner)["items"])
assert not call("GET", "/knowledge/documents", token=other)["items"]
query = {"query": "What light does chlorophyll absorb for photosynthesis?", "documentIds": [doc["id"]], "topK": 3}
response = call("POST", "/knowledge/query", query, owner)
assert response["grounded"] and response["simulated"] and response["citations"]
assert any(citation["documentId"] == doc["id"] for citation in response["citations"])
call("POST", "/knowledge/query", query, other, expected=403)
cross = call("POST", "/knowledge/query", {"query": query["query"]}, other)
assert not cross["citations"]
print("PASS document text -> hash embeddings -> retrieval -> citations, isolated workspaces")
failures = 0
try:
    quiz = call("POST", "/learning/quizzes/generate", {
        "topic": "Photosynthesis", "questionCount": 2, "sourceText": "Chlorophyll absorbs light.",
    }, owner, expected=201)
    assert quiz["questions"]
    attempt = call("POST", "/learning/quizzes/" + quiz["id"] + "/submit",
                   {"answers": [0] * len(quiz["questions"])}, owner)
    assert attempt["totalQuestions"] == len(quiz["questions"])
    print("PASS quiz generated and submitted")
except (RuntimeError, AssertionError) as error:
    print(f"FAIL quiz: {error}")
    failures += 1
try:
    deck = call("POST", "/learning/flashcards/decks/generate", {
        "topic": "Photosynthesis", "cardCount": 2, "sourceText": "Chlorophyll absorbs light.",
    }, owner, expected=201)
    assert deck["id"]
    print("PASS flashcard deck generated")
except (RuntimeError, AssertionError) as error:
    print(f"FAIL flashcards: {error}")
    failures += 1
analytics = call("GET", "/learning/analytics", token=owner)
tracked = ("totalDocuments", "totalIndexedChunks", "totalQuizzes", "totalQuizAttempts", "totalFlashcardDecks")
print("Analytics:", {key: analytics[key] for key in tracked})
assert analytics["totalDocuments"] >= 1 and analytics["totalIndexedChunks"] >= 1
raise SystemExit(int(bool(failures)))
