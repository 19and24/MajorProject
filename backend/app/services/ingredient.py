import csv
from functools import lru_cache
from pathlib import Path
import re

from sqlalchemy.orm import Session

from app.core.category_emojis import CATEGORY_EMOJIS, DEFAULT_EMOJI
from app.core.responses import api_error, pagination
from app.crud import ingredient as ingredient_crud
from app.models.ingredient import Ingredient
from app.schemas.ingredient import IngredientCreate

_MAPPING_CSV_PATH = Path(__file__).resolve().parents[2] / "data" / "ingredient_mapping.csv"
_QUANTITY_NOISE_RE = re.compile(
    r"^(?:\d+(?:[./~]\d+)?(?:kg|mg|ml|g|l|리터|개|쪽|호|컵|큰술|작은술|꼬집|장|봉|팩|줌|스푼|공기|알|모|대|토막|조각|줄기|뿌리|통|마리|인분|줄|단|송이|포기|묶음|톨|움큼|판|근|캔|병)?)$",
    re.IGNORECASE,
)
_PACKAGING_WORDS = {"한판", "한팩", "한봉", "한통", "한근", "모음", "세트", "대용량", "특가"}


@lru_cache(maxsize=1)
def _alias_map() -> dict[str, str]:
    if not _MAPPING_CSV_PATH.exists():
        return {}
    mapping: dict[str, str] = {}
    with _MAPPING_CSV_PATH.open("r", encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f):
            canonical = (row.get("canonical_name") or "").strip()
            if not canonical:
                continue
            candidates = [canonical]
            included = row.get("included_names") or ""
            candidates.extend(part.strip() for part in included.split("|") if part.strip())
            for alias in candidates:
                lower = alias.lower()
                compact = re.sub(r"\s+", "", lower)
                mapping.setdefault(lower, canonical)
                if compact:
                    mapping.setdefault(compact, canonical)
    return mapping


def _resolve_alias(text: str) -> str | None:
    cleaned = text.strip().lower()
    if not cleaned:
        return None
    aliases = _alias_map()
    return aliases.get(cleaned) or aliases.get(re.sub(r"\s+", "", cleaned))


def _fallback_keywords(keyword: str) -> list[str]:
    stripped = keyword.strip()
    if not stripped:
        return []

    results: list[str] = []
    seen = {stripped}

    def add(candidate: str | None) -> None:
        if not candidate:
            return
        c = candidate.strip()
        if c and c not in seen:
            seen.add(c)
            results.append(c)

    add(_resolve_alias(stripped))

    raw_tokens = [tok.strip() for tok in re.split(r"[\s(),/]+", stripped) if tok.strip()]
    tokens = [
        tok
        for tok in raw_tokens
        if not _QUANTITY_NOISE_RE.match(tok) and tok not in _PACKAGING_WORDS
    ]

    if len(tokens) >= 2:
        joined = " ".join(tokens)
        add(_resolve_alias(joined))
        add(joined)
        first_two = " ".join(tokens[:2])
        add(_resolve_alias(first_two))
        add(first_two)

    for tok in tokens:
        add(_resolve_alias(tok))
        add(tok)

    return results


def serialize(item: Ingredient) -> dict:
    return {"id": item.id, "name": item.name, "category": item.category, "emoji": item.emoji}


def parse_sort(sort: str) -> tuple[str, bool]:
    field, separator, direction = sort.partition(",")
    if not separator or field not in ingredient_crud.SORT_COLUMNS or direction not in {"asc", "desc"}:
        raise api_error(400, "정렬 조건이 올바르지 않습니다.", "INVALID_SORT")
    return field, direction == "desc"


def get_ingredient(db: Session, ingredient_id: int) -> dict:
    item = ingredient_crud.get(db, ingredient_id)
    if item is None:
        raise api_error(404, "표준 식재료를 찾을 수 없습니다.", "INGREDIENT_NOT_FOUND")
    return serialize(item)


def list_ingredients(db: Session, *, keyword: str | None, category: str | None,
                     page: int, size: int, sort: str) -> dict:
    sort_field, descending = parse_sort(sort)
    items, total = ingredient_crud.get_many(
        db, keyword=keyword, category=category, page=page, size=size,
        sort_field=sort_field, descending=descending,
    )
    if total == 0 and keyword and keyword.strip():
        for candidate in _fallback_keywords(keyword):
            cand_items, cand_total = ingredient_crud.get_many(
                db, keyword=candidate, category=category, page=page, size=size,
                sort_field=sort_field, descending=descending,
            )
            if cand_total > 0:
                return pagination([serialize(item) for item in cand_items], page, size, cand_total)
    return pagination([serialize(item) for item in items], page, size, total)


def create_or_get_ingredient(db: Session, body: IngredientCreate) -> dict:
    cleaned_name = body.name.strip()
    if not cleaned_name:
        raise api_error(422, "식재료 이름을 입력해주세요.", "VALIDATION_ERROR")

    existing = ingredient_crud.get_by_name(db, cleaned_name)
    if existing is not None:
        return serialize(existing)

    canonical = _resolve_alias(cleaned_name)
    if canonical:
        canonical_existing = ingredient_crud.get_by_name(db, canonical)
        if canonical_existing is not None:
            return serialize(canonical_existing)

    category = (body.category or "").strip() or "기타"
    emoji = (body.emoji or "").strip() or CATEGORY_EMOJIS.get(category, DEFAULT_EMOJI)
    created = ingredient_crud.create(db, name=cleaned_name, category=category, emoji=emoji)
    return serialize(created)


def list_categories(db: Session) -> list[dict]:
    return [
        {"name": name, "emoji": CATEGORY_EMOJIS.get(name, DEFAULT_EMOJI)}
        for name in ingredient_crud.get_categories(db)
    ]
