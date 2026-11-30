"""Scans a single photo for multiple food items (name/category/expiry) via Gemini Vision.

Category ids are constrained to the Android app's fixed CATEGORIES list
(app/model/Category.kt) so results can flow straight into the existing add-item UI
without a separate mapping step.
"""
import json
import re
from datetime import date, datetime, timedelta, timezone
from typing import Any

import httpx

from app.config import settings
from app.core.responses import api_error

GEMINI_ENDPOINT = (
    "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
)
KST = timezone(timedelta(hours=9))

# Keep in sync with app/src/main/java/com/example/cleanoutfridge/model/Category.kt
CATEGORY_DEFAULT_DAYS: dict[str, int] = {
    "유제품": 7,
    "계란": 21,
    "육류": 3,
    "해산물": 3,
    "채소": 7,
    "과일": 5,
    "두부/콩": 5,
    "곡물/면": 30,
    "가공식품": 14,
    "김치/반찬": 14,
    "음료": 30,
    "기타": 7,
}

_PROMPT = """\
너는 사진 속 식재료를 인식하는 비전 AI다. 오늘 날짜(한국 기준)는 {today}이다. 사진에 보이는 모든 식재료를 찾아 JSON으로만 답해라.

각 식재료마다 다음 필드를 채워라:
- name: 한국어 식재료 이름 (예: "우유", "계란", "삼겹살", "두부")
- category: 반드시 다음 목록 중 하나의 값으로만: {categories}
- emoji: 식재료를 표현하는 이모지 1개
- confidence: 인식 확신도 0~100 정수
- expiry_date: 포장에 "소비기한", "유통기한", "EXP", "까지" 등의 날짜가 실제로 읽히면 "YYYY-MM-DD" 문자열로 적어라. 날짜가 안 보이거나 흐릿하면 반드시 null로 둬라.
  - 한국 표기 예시: 2026.12.10, 26.12.10, 261210 → "2026-12-10"
  - 연도 없이 월/일만 보이면(예: 12.15) 오늘({today}) 기준 가장 가까운 다가오는 날짜로 해석해라.
  - "제조일자", "MFG", "생산일"은 유통기한이 아니므로 절대 넣지 마라.
- expiry_days: expiry_date를 읽었을 때는 그 날짜와 오늘({today}) 사이의 일수, expiry_date가 null일 때는 해당 식재료 카테고리의 일반적인 냉장 보관 일수(반드시 1 이상 양수). 날짜를 모를 때 절대 0을 넣지 마라.

날짜를 포장지 사진에서 실제로 읽어서 expiry_date를 채웠으면 confidence를 90 이상으로 높게 주고, 추정했으면 70~85 정도로 줘라.
사진에서 같은 재료가 여러 개 보여도 한 항목으로 합치고, 서로 다른 물건이 2개 이상 보이면 모두 각각 항목으로 추출해라. 식재료가 아예 안 보이면 빈 리스트를 반환해라.
반드시 아래 형식의 순수 JSON만 반환하고, 코드블록이나 설명 문구를 절대 붙이지 마라.

{{"items": [{{"name": "...", "category": "...", "emoji": "...", "confidence": 92, "expiry_date": "2026-12-10", "expiry_days": 10}}]}}
"""


def _extract_json(text: str) -> dict[str, Any]:
    cleaned = text.strip()
    cleaned = re.sub(r"^```(?:json)?\s*", "", cleaned)
    cleaned = re.sub(r"\s*```$", "", cleaned)
    return json.loads(cleaned)


def _parse_confidence(value: Any) -> int:
    if isinstance(value, bool) or value is None:
        return 70
    if isinstance(value, (int, float)):
        parsed = int(value)
    elif isinstance(value, str):
        cleaned = value.strip().rstrip("%").strip()
        try:
            parsed = int(float(cleaned))
        except ValueError:
            return 70
    else:
        return 70
    return max(0, min(100, parsed))


def _parse_expiry_date(value: Any, *, today: date) -> int | None:
    if not isinstance(value, str):
        return None
    cleaned = value.strip().rstrip(".")
    if not cleaned:
        return None

    # Strip trailing time component if present (e.g. "2026-12-10T00:00:00" or "2026.12.10 12:00")
    date_part = re.split(r"[T\s]", cleaned, maxsplit=1)[0]

    parsed_date: date | None = None
    if m := re.fullmatch(r"(\d{4})[./-](\d{1,2})[./-](\d{1,2})", date_part):
        y, mo, d = int(m.group(1)), int(m.group(2)), int(m.group(3))
        try:
            parsed_date = date(y, mo, d)
        except ValueError:
            return None
    elif m := re.fullmatch(r"(\d{2})[./-](\d{1,2})[./-](\d{1,2})", date_part):
        y, mo, d = 2000 + int(m.group(1)), int(m.group(2)), int(m.group(3))
        try:
            parsed_date = date(y, mo, d)
        except ValueError:
            return None
    elif re.fullmatch(r"\d{8}", date_part):
        try:
            parsed_date = date(int(date_part[:4]), int(date_part[4:6]), int(date_part[6:8]))
        except ValueError:
            return None
    elif re.fullmatch(r"\d{6}", date_part):
        try:
            parsed_date = date(2000 + int(date_part[:2]), int(date_part[2:4]), int(date_part[4:6]))
        except ValueError:
            return None

    if parsed_date is None:
        return None
    delta = (parsed_date - today).days
    return delta if 0 <= delta <= 3650 else None


def _parse_expiry_days(value: Any, category: str) -> int:
    default_days = CATEGORY_DEFAULT_DAYS[category]
    if isinstance(value, bool) or value is None:
        return default_days
    if isinstance(value, (int, float)):
        parsed = int(value)
    elif isinstance(value, str):
        try:
            parsed = int(float(value.strip()))
        except ValueError:
            return default_days
    else:
        return default_days
    return parsed if parsed >= 1 else default_days


async def scan_image(image_bytes: bytes, mime_type: str) -> list[dict[str, Any]]:
    if not settings.GEMINI_API_KEY:
        raise api_error(503, "서버에 GEMINI_API_KEY가 설정되지 않았습니다.", "VISION_NOT_CONFIGURED")

    import base64

    today_kst = datetime.now(KST).date()
    prompt = _PROMPT.format(
        categories=", ".join(CATEGORY_DEFAULT_DAYS.keys()),
        today=today_kst.isoformat(),
    )
    payload = {
        "contents": [
            {
                "parts": [
                    {"text": prompt},
                    {
                        "inline_data": {
                            "mime_type": mime_type,
                            "data": base64.b64encode(image_bytes).decode("ascii"),
                        }
                    },
                ]
            }
        ],
        "generationConfig": {"temperature": 0.2, "responseMimeType": "application/json"},
    }

    url = GEMINI_ENDPOINT.format(model=settings.GEMINI_MODEL)

    try:
        async with httpx.AsyncClient(timeout=30) as client:
            response = await client.post(
                url, params={"key": settings.GEMINI_API_KEY}, json=payload
            )
    except httpx.RequestError as exc:
        raise api_error(502, "AI 서버에 연결할 수 없습니다.", "VISION_REQUEST_FAILED") from exc

    if response.status_code != 200:
        raise api_error(
            502,
            f"AI 인식에 실패했습니다. (status={response.status_code})",
            "VISION_REQUEST_FAILED",
        )

    try:
        body = response.json()
        text = body["candidates"][0]["content"]["parts"][0]["text"]
        parsed = _extract_json(text)
        if not isinstance(parsed, dict):
            raise ValueError("Expected JSON object")
        raw_items = parsed.get("items", [])
        if raw_items is None:
            raw_items = []
        if not isinstance(raw_items, list):
            raise ValueError("Expected items list")
    except (KeyError, IndexError, TypeError, ValueError, AttributeError, json.JSONDecodeError) as exc:
        raise api_error(502, "AI 응답을 해석할 수 없습니다.", "VISION_PARSE_FAILED") from exc

    items: list[dict[str, Any]] = []
    for raw in raw_items:
        if not isinstance(raw, dict):
            continue
        name = str(raw.get("name", "")).strip()
        if not name:
            continue
        category = str(raw.get("category", "기타")).strip()
        if category not in CATEGORY_DEFAULT_DAYS:
            category = "기타"
        confidence = _parse_confidence(raw.get("confidence"))
        ocr_days = _parse_expiry_date(raw.get("expiry_date"), today=today_kst)
        expiry_days = (
            ocr_days
            if ocr_days is not None
            else _parse_expiry_days(raw.get("expiry_days"), category)
        )
        emoji = str(raw.get("emoji") or "🍱")
        items.append(
            {
                "name": name,
                "category": category,
                "emoji": emoji,
                "confidence": confidence,
                "expiry_days": expiry_days,
            }
        )
    return items
