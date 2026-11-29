"""Reranks rule-based recipe candidates using Gemini and compensates for DB parsing gaps.

Falls back cleanly (`None`) on missing API keys, network errors, timeouts, or invalid
responses so callers can return `RULE_BASED_FALLBACK` without failing user requests.
"""
import json
import logging
import re
from typing import Any

import httpx

from app.config import settings

logger = logging.getLogger(__name__)

GEMINI_ENDPOINT = (
    "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
)
AI_TIMEOUT_SECONDS = 10.0
AI_MAX_CANDIDATES = 25
_MAX_MISSING_PER_RECIPE = 12

_PROMPT = """\
너는 냉장고 털이(냉털) 요리 추천 AI다.
아래 사용자가 선택한 냉장고 식재료(`fridgeItems`)와 DB 룰 기반 후보 레시피 목록(`candidates`)을 보고, 실제 조리 가능성과 재료 활용 효율이 높은 순서대로 후보 레시피를 재정렬하고 각 레시피의 추천 사유를 작성해라.

중요한 데이터 보정 지침:
1. 후보 레시피의 재료 목록(`have`, `missing`)은 외부 레시피 CSV를 자동 파싱/표준화한 데이터라 일부 재료가 유실되거나(`originalName` 참고) 변형되었을 수 있고, 기본 양념/고명류가 `missing`에 섞여 있을 수 있다.
2. 레시피 제목(`title`)과 보유 재료(`have`), 부족 재료(`missing`의 `name`/`originalName`/`amount`), 냉장고 재고(`fridgeItems`)를 함께 대조해 실제 요리 가능성을 판단해라:
   - 요리의 핵심 주재료가 실제로 빠져 있고 대체가 어려우면 순위와 점수를 낮춰라.
   - `missing` 항목이 기본 양념/물/고명 수준이거나, 냉장고의 유사 재료·부위로 대체·생략 가능하면 순위를 높여라.
3. `prioritizeExpiring`이 true면 소비기한이 임박한 재료(`expiring: true` 또는 `daysUntilDeadline`이 작은 재료)를 실제로 잘 소진하는 레시피를 최우선으로 올려라.
4. 반드시 입력 `candidates`에 존재하는 `recipeId`만 반환해라. 새 레시피를 만들어내지 마라.
5. `reason`은 한국어 1문장으로, 보유/임박 재료를 어떻게 활용하는지 자연스럽게 써라.

출력은 반드시 아래 순수 JSON만 반환해라(코드블록/설명 금지):
{{"rankings": [{{"recipeId": 123, "score": 0.92, "reason": "한국어 1문장 추천 사유"}}]}}

입력 데이터:
{context_json}
"""


def _extract_json(text: str) -> dict[str, Any]:
    cleaned = text.strip()
    cleaned = re.sub(r"^```(?:json)?\s*", "", cleaned)
    cleaned = re.sub(r"\s*```$", "", cleaned)
    return json.loads(cleaned)


def _compact_ingredient(item: dict[str, Any], *, include_amount: bool) -> dict[str, Any]:
    entry: dict[str, Any] = {"name": item["name"]}
    original_name = item.get("originalName")
    if original_name and original_name != item["name"]:
        entry["originalName"] = original_name
    if item.get("ownershipStatus") == "EXPIRING":
        entry["expiring"] = True
    if include_amount and item.get("amount"):
        entry["amount"] = item["amount"]
    return entry


def _build_candidate_payload(candidates: list[dict[str, Any]]) -> list[dict[str, Any]]:
    payload: list[dict[str, Any]] = []
    for row in candidates[:AI_MAX_CANDIDATES]:
        recipe = row["recipe"]
        ingredients = row.get("ingredients", [])
        have = [
            _compact_ingredient(ing, include_amount=False)
            for ing in ingredients
            if ing.get("ownershipStatus") in ("AVAILABLE", "EXPIRING")
        ]
        missing = [
            _compact_ingredient(ing, include_amount=True)
            for ing in ingredients
            if ing.get("ownershipStatus") == "MISSING"
        ][:_MAX_MISSING_PER_RECIPE]

        payload.append({
            "recipeId": recipe["id"],
            "title": recipe["title"],
            "method": recipe.get("method"),
            "type": recipe.get("type"),
            "cooktime": recipe.get("cooktime"),
            "ruleScore": row.get("score"),
            "matchRate": row.get("matchRate"),
            "expiringTargeted": row.get("expiringTargeted"),
            "have": have,
            "missing": missing,
        })
    return payload


def _parse_rankings(
    raw_rankings: list[Any],
    candidates: list[dict[str, Any]],
    limit: int,
) -> list[dict[str, Any]] | None:
    candidates_by_id = {row["recipe"]["id"]: row for row in candidates}
    reranked: list[dict[str, Any]] = []
    seen_ids: set[int] = set()

    for entry in raw_rankings:
        if not isinstance(entry, dict):
            continue
        recipe_id = entry.get("recipeId")
        if (
            not isinstance(recipe_id, int)
            or isinstance(recipe_id, bool)
            or recipe_id not in candidates_by_id
            or recipe_id in seen_ids
        ):
            continue

        seen_ids.add(recipe_id)
        item = dict(candidates_by_id[recipe_id])

        raw_score = entry.get("score")
        if isinstance(raw_score, (int, float)) and not isinstance(raw_score, bool):
            item["score"] = round(max(0.0, min(1.0, float(raw_score))), 4)

        raw_reason = entry.get("reason")
        if isinstance(raw_reason, str) and raw_reason.strip():
            item["recommendationReason"] = raw_reason.strip()

        reranked.append(item)

    if not reranked:
        return None

    for row in candidates:
        if len(reranked) >= limit:
            break
        recipe_id = row["recipe"]["id"]
        if recipe_id not in seen_ids:
            seen_ids.add(recipe_id)
            reranked.append(dict(row))

    return reranked[:limit]


def rerank_recipes(
    *,
    selected_items: list[dict[str, Any]],
    candidates: list[dict[str, Any]],
    prioritize_expiring: bool,
    limit: int,
) -> list[dict[str, Any]] | None:
    """Reranks candidate recipes via Gemini; returns None on unavailability or parse errors."""
    if not settings.GEMINI_API_KEY or not candidates:
        return None

    context = {
        "prioritizeExpiring": prioritize_expiring,
        "fridgeItems": selected_items,
        "candidates": _build_candidate_payload(candidates),
    }
    prompt = _PROMPT.format(context_json=json.dumps(context, ensure_ascii=False))
    payload = {
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"temperature": 0.2, "responseMimeType": "application/json"},
    }
    url = GEMINI_ENDPOINT.format(model=settings.GEMINI_MODEL)

    try:
        with httpx.Client(timeout=AI_TIMEOUT_SECONDS) as client:
            response = client.post(
                url, params={"key": settings.GEMINI_API_KEY}, json=payload
            )
    except httpx.HTTPError as exc:
        logger.warning("Gemini recommendation rerank request failed: %s", type(exc).__name__)
        return None

    if response.status_code != 200:
        logger.warning("Gemini recommendation rerank returned status %s", response.status_code)
        return None

    try:
        body = response.json()
        text = body["candidates"][0]["content"]["parts"][0]["text"]
        parsed = _extract_json(text)
        raw_rankings = parsed.get("rankings")
        if not isinstance(raw_rankings, list):
            return None
    except (KeyError, IndexError, TypeError, ValueError, json.JSONDecodeError) as exc:
        logger.warning("Gemini recommendation rerank parse failed: %s", type(exc).__name__)
        return None

    return _parse_rankings(raw_rankings, candidates, limit)
