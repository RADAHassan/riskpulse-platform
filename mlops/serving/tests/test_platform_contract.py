"""Team API contract (risk-service -> ml-service /predict): banking fields in, camelCase out."""

import csv
import os

from app.config import get_settings
from app.feature_bridge import FeatureBridge


def _platform(amount: float, tx: str = "6f1c0e5e-1d2b-4b7a-9c1e-0a1b2c3d4e5f") -> dict:
    return {
        "transactionId": tx, "type": "TRANSFER", "method": "ONLINE", "amount": amount, "currency": "MAD",
        "hourOfDay": 14, "accountType": "CHECKING", "accountAgeDays": 120, "balanceBefore": 5000.0,
        "customerAgeYears": 34,
    }


def _demo_rows():
    path = get_settings().artifacts_dir / "demo_transactions.csv"
    with path.open(newline="", encoding="utf-8") as fh:
        rows = list(csv.DictReader(fh))
    counts = {}
    for r in rows:
        counts[f"{float(r['amount']):.2f}"] = counts.get(f"{float(r['amount']):.2f}", 0) + 1
    return [r for r in rows if counts[f"{float(r['amount']):.2f}"] == 1]


def test_service_token_header_is_accepted(client):
    token = {"X-Service-Token": os.environ["SERVICE_KEY"]}
    assert client.post("/predict", json=_platform(12.34), headers=token).status_code == 200
    assert client.post("/predict", json=_platform(12.34), headers={"X-Service-Token": "wrong"}).status_code == 401
    assert client.post("/predict", json=_platform(12.34)).status_code == 401


def test_platform_response_matches_risk_service_record(client, headers):
    r = client.post("/predict", json=_platform(9999.99), headers=headers)
    assert r.status_code == 200
    body = r.json()
    # fields read by risk-service (MlPrediction): prediction, probability, uncertainty, modelVersion, inferenceTimeMs
    assert body["prediction"] in ("FRAUD", "LEGIT")
    assert 0.0 <= body["probability"] <= 1.0
    assert 0.0 <= body["uncertainty"] <= 1.0
    assert body["modelVersion"]
    assert isinstance(body["inferenceTimeMs"], int) and body["inferenceTimeMs"] >= 1
    assert body["transactionId"] == "6f1c0e5e-1d2b-4b7a-9c1e-0a1b2c3d4e5f"
    assert body["featureSource"] in ("ulb-replay", "neutral")


def test_unknown_amount_uses_neutral_components(client, headers):
    body = client.post("/predict", json=_platform(123456.78), headers=headers).json()
    assert body["featureSource"] == "neutral"


def test_demo_amount_replays_the_real_ulb_row(client, headers):
    rows = _demo_rows()
    fraud = next(r for r in rows if r["is_fraud"] == "1")
    body = client.post("/predict", json=_platform(float(fraud["amount"])), headers=headers).json()
    assert body["featureSource"] == "ulb-replay"
    # same score as sending the ULB row directly
    native = client.post("/predict", json={"amount": float(fraud["amount"]),
                                            "features": [float(fraud[f"v{i}"]) for i in range(1, 29)]},
                         headers=headers).json()
    assert abs(native["probability"] - body["probability"]) < 1e-9


def test_replayed_frauds_are_never_all_approved(client, headers):
    frauds = [r for r in _demo_rows() if r["is_fraud"] == "1"][:20]
    decisions = [client.post("/predict", json=_platform(float(r["amount"])), headers=headers).json()["decision"]
                 for r in frauds]
    assert any(d != "APPROVE" for d in decisions)


def test_platform_validation(client, headers):
    assert client.post("/predict", json={**_platform(10.0), "amount": -5}, headers=headers).status_code == 422
    assert client.post("/predict", json={**_platform(10.0), "hourOfDay": 25}, headers=headers).status_code == 422
    assert client.post("/predict", json={"type": "TRANSFER"}, headers=headers).status_code == 422


def test_ulb_format_still_supported(client, headers, legit_payload):
    body = client.post("/predict", json=legit_payload, headers=headers).json()
    assert "model_version" in body and "conformal_set" in body


def test_bridge_skips_ambiguous_amounts(tmp_path):
    header = "amount," + ",".join(f"v{i}" for i in range(1, 29)) + ",is_fraud\n"
    zeros = ",".join(["0"] * 28)
    (tmp_path / "d.csv").write_text(header + f"10.00,{zeros},0\n10.00,{zeros},1\n11.50,{zeros},0\n", encoding="utf-8")
    bridge = FeatureBridge.from_csv(tmp_path / "d.csv")
    assert len(bridge) == 1
    assert bridge.components(10.0)[1] == "neutral"
    assert bridge.components(11.5)[1] == "ulb-replay"
    assert FeatureBridge.from_csv(tmp_path / "missing.csv").components(11.5)[1] == "neutral"
