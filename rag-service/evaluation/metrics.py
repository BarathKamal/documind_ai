"""Retrieval quality metrics for labeled synthetic queries."""
from collections.abc import Sequence


def summarize(outcomes: Sequence[bool], reciprocal_ranks: Sequence[float]) -> dict[str, float | int]:
    if not outcomes or not reciprocal_ranks:
        raise ValueError("Evaluation needs outcome and ranked-evidence examples.")
    return {"case_count": len(outcomes), "outcome_accuracy": sum(outcomes) / len(outcomes),
            "hit_rate": sum(rank > 0 for rank in reciprocal_ranks) / len(reciprocal_ranks),
            "mean_reciprocal_rank": sum(reciprocal_ranks) / len(reciprocal_ranks)}
