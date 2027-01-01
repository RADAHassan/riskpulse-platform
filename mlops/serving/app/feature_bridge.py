"""Bridge between platform transactions and the ULB feature space of the model.

The model scores `Amount + V1..V28`, where V1..V28 are anonymised PCA components of the ULB Credit Card
Fraud dataset. A transaction created on the platform (transfer, withdrawal, deposit) has an amount but no
such components, and they cannot be computed from banking fields. Two honest options are used:

* ``ulb-replay``: the amount matches exactly one real row of ``demo_transactions.csv`` (held-out ULB rows
  shipped with the model). The simulator creates transactions with those amounts, so the model sees the
  real components of that row. This is how the demo shows real fraud / review / approve behaviour.
* ``neutral``: otherwise V1..V28 are set to 0, the mean of the centred PCA components. The score then
  depends on the amount only and is low: the transaction is usually approved.

Every response says which one was used (``featureSource``), so nothing is hidden from the caller.
"""

from __future__ import annotations

import csv
import logging
from pathlib import Path

logger = logging.getLogger("riskpulse.serving.bridge")

N_COMPONENTS = 28
NEUTRAL = [0.0] * N_COMPONENTS


def _key(amount: float) -> str:
    return f"{amount:.2f}"


class FeatureBridge:
    def __init__(self, rows: dict[str, list[float]] | None = None) -> None:
        self._rows = rows or {}

    @classmethod
    def from_csv(cls, path: Path) -> FeatureBridge:
        if not path.exists():
            logger.warning("demo transactions not found at %s: every platform request uses neutral components", path)
            return cls()
        counts: dict[str, int] = {}
        rows: dict[str, list[float]] = {}
        with path.open(newline="", encoding="utf-8") as fh:
            for row in csv.DictReader(fh):
                key = _key(float(row["amount"]))
                counts[key] = counts.get(key, 0) + 1
                rows[key] = [float(row[f"v{i}"]) for i in range(1, N_COMPONENTS + 1)]
        unique = {k: v for k, v in rows.items() if counts[k] == 1}  # ambiguous amounts are never replayed
        logger.info("feature bridge: %d replayable ULB rows (%d ambiguous amounts skipped)",
                    len(unique), len(rows) - len(unique))
        return cls(unique)

    def __len__(self) -> int:
        return len(self._rows)

    def components(self, amount: float) -> tuple[list[float], str]:
        found = self._rows.get(_key(amount))
        if found is not None:
            return list(found), "ulb-replay"
        return list(NEUTRAL), "neutral"
