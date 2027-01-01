"""Alertmanager webhook receiver with a minimal SOAR playbook.

* Every alert is logged (stdout) and kept in memory: GET /alerts.
* SOAR playbook "record-security-incident": a firing alert labelled `application=security` (SIEM rules of the
  gateway, Trivy Operator findings) is written automatically as a SECURITY_INCIDENT event in the append-only audit
  trail (audit-service I-06, header X-Service-Token). Administrators then see it on the Audit page next to the
  business events, with the alert name, severity and description. GET /incidents lists what the playbook did.

Configuration (environment): AUDIT_URL (e.g. http://audit-service:8086), INTERNAL_SERVICE_TOKEN. Without them the
playbook only logs (demo mode), it never fails the webhook.
"""

import hashlib
import json
import os
import sys
import urllib.request
from collections import deque
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer

RECEIVED: deque = deque(maxlen=200)
INCIDENTS: deque = deque(maxlen=200)
AUDIT_URL = os.environ.get("AUDIT_URL", "").rstrip("/")
TOKEN = os.environ.get("INTERNAL_SERVICE_TOKEN", "")


def record_incident(alert: dict) -> dict:
    """Playbook: firing security alert -> SECURITY_INCIDENT in the audit trail."""
    labels, notes = alert.get("labels", {}), alert.get("annotations", {})
    name = labels.get("alertname", "unknown")
    fingerprint = alert.get("fingerprint") or hashlib.sha256(json.dumps(labels, sort_keys=True).encode()).hexdigest()[:16]
    event = {
        "eventType": "SECURITY_INCIDENT",
        "entityType": "ALERT",
        "entityId": f"{name}-{fingerprint}"[:64],
        "actorRole": "SYSTEM",
        "payload": {
            "alertname": name, "severity": labels.get("severity"), "category": labels.get("category", "posture"),
            "summary": notes.get("summary"), "description": notes.get("description"), "runbook": notes.get("runbook"),
            "startsAt": alert.get("startsAt"),
        },
        "occurredAt": datetime.now(timezone.utc).isoformat(),
        "correlationId": f"alert-{fingerprint}"[:64],
        "sourceService": "soar-playbook",
    }
    outcome = "logged-only"
    if AUDIT_URL and TOKEN:
        req = urllib.request.Request(  # noqa: S310 - fixed internal URL from configuration
            f"{AUDIT_URL}/internal/audit/events", data=json.dumps(event).encode(), method="POST",
            headers={"Content-Type": "application/json", "X-Service-Token": TOKEN, "X-Correlation-Id": event["correlationId"]})
        try:
            with urllib.request.urlopen(req, timeout=3) as resp:  # noqa: S310
                outcome = f"audited ({resp.status})"
        except Exception as exc:  # noqa: BLE001 - the webhook must never fail because of the playbook
            outcome = f"audit failed: {exc.__class__.__name__}"
    incident = {"alertname": name, "severity": labels.get("severity"), "action": "record-security-incident", "outcome": outcome}
    INCIDENTS.append(incident)
    print(json.dumps({"soar": incident}), flush=True)
    return incident


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):  # noqa: N802 - http.server API
        length = min(int(self.headers.get("Content-Length", "0")), 1_000_000)
        try:
            payload = json.loads(self.rfile.read(length) or b"{}")
        except json.JSONDecodeError:
            self.send_response(400)
            self.end_headers()
            return
        for alert in payload.get("alerts", []):
            entry = {
                "channel": self.path.strip("/") or "default",
                "status": alert.get("status"),
                "alertname": alert.get("labels", {}).get("alertname"),
                "severity": alert.get("labels", {}).get("severity"),
                "application": alert.get("labels", {}).get("application"),
                "summary": alert.get("annotations", {}).get("summary"),
            }
            RECEIVED.append(entry)
            print(json.dumps(entry), flush=True)
            if entry["status"] == "firing" and entry["application"] == "security":
                record_incident(alert)
        self.send_response(200)
        self.end_headers()

    def do_GET(self):  # noqa: N802
        data = {"/alerts": RECEIVED, "/incidents": INCIDENTS}.get(self.path.split("?")[0])
        body = json.dumps(list(data) if data is not None else {"error": "not found"}).encode()
        self.send_response(200 if data is not None else 404)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *_args):
        return


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 9000
    HTTPServer(("0.0.0.0", port), Handler).serve_forever()  # noqa: S104 - container-internal service
