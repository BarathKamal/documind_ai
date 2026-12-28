"""Evaluate the actual Retriever Agent over labeled scope and query cases."""
from evaluation.metrics import summarize
from schemas.internal.retrieval import RetrievalScope


def evaluate_retrieval(agent, cases):
    outcomes = []
    reciprocal_ranks = []
    for case in cases:
        scope = RetrievalScope(user_id=case["user_id"], allowed_document_ids=tuple(case["allowed_document_ids"]))
        result = agent.retrieve(case["question"], scope)
        outcomes.append(result.status == case["status"])
        if "expected_document_id" in case:
            ranks = [rank for rank, item in enumerate(result.evidence, start=1)
                     if item.document_id == case["expected_document_id"]]
            reciprocal_ranks.append(1 / ranks[0] if ranks else 0.0)
    return summarize(outcomes, reciprocal_ranks)
