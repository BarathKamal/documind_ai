"""Deterministic, local OpenAI-compatible test double for the Docker integration suite."""
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


class Handler(BaseHTTPRequestHandler):
    """Serve only the structured responses exercised by the regression test."""

    def do_GET(self):
        self.send_response(200)
        self.end_headers()

    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        payload = json.loads(request["messages"][-1]["content"])
        if "evidence" in payload:
            evidence = payload["evidence"][0]
            result = {"answer": evidence["text"], "grounded": True, "blocked": False,
                      "sources": [{"document_id": evidence["document_id"], "document": evidence["filename"],
                                   "page": evidence["page"] or None, "chunk_id": evidence["chunk_id"],
                                   "score": evidence["score"]}], "reason": None}
        elif "cited_evidence" in payload:
            result = {"supported": any(payload["answer"] == item["text"] for item in payload["cited_evidence"])}
        elif "authorized_documents" in payload:
            result = {"query": "annual leave"}
        else:
            self.send_error(400)
            return
        response = {"id": "chatcmpl-phase9-test", "object": "chat.completion", "created": 1,
                    "model": request["model"], "choices": [{"index": 0, "message":
                    {"role": "assistant", "content": json.dumps(result)}, "finish_reason": "stop"}],
                    "usage": {"prompt_tokens": 20, "completion_tokens": 10, "total_tokens": 30}}
        body = json.dumps(response).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
