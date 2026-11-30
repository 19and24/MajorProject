import csv
from functools import lru_cache
from pathlib import Path
import re

from sqlalchemy.orm import Session

from app.core.category_emojis import CATEGORY_EMOJIS, DEFAULT_EMOJI
from app.core.responses import api_error, pagination
from app.crud import ingredient as ingredient_crud
from app.models.ingredient import Ingredient

_MAPPING_CSV_PATH = Path(__file__).resolve().parents[2] / "data" / "ingredient_mapping.csv"
_QUANTITY_NOISE_RE = re.compile(
    r"^(?:\d+(?:[./~]\d+)?(?:kg|mg|ml|g|l|리터|개|쪽|호|컵|큰술|작은술|꼬집|장|봉|팩|줌|스푼|공기|알|모|대|토막|조각|줄기|뿌리|통|마리|인분|줄|단|송이|포기|묶음|톨|움큼|판|근|캔|병)?)$",
    re.IGNORECASE,
)
_PACKAGING_WORDS = {"한판", "한팩", "한봉", "한통", "한근", "모음", "세트", "대용량", "특가"}


@lru_cache(maxsize=1)
def _alias_index() -> tuple[dict[str, str], list[tuple[str, tuple[str, ...]]]]:
    if not _MAPPING_CSV_PATH.exists():
        return {}, []
    alias_to_canonical: dict[str, str] = {}
    rows: list[tuple[str, tuple[str, ...]]] = []
    with _MAPPING_CSV_PATH.open("r", encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f):
            canonical = (row.get("canonical_name") or "").strip()
            if not canonical:
                continue
            included = tuple(
                part.strip()
                for part in (row.get("included_names") or "").split("|")
                if part.strip()
            )
            rows.append((canonical, included))
            for alias in (canonical, *included):
                lower = alias.lower()
                compact = re.sub(r"\s+", "", lower)
                alias_to_canonical.setdefault(lower, canonical)
                if compact:
                    alias_to_canonical.setdefault(compact, canonical)
    return alias_to_canonical, rows


def _lookup_exact_alias(text: str) -> str | None:
    cleaned = text.strip().lower()
    if not cleaned:
        return None
    alias_to_canonical, _ = _alias_index()
    return alias_to_canonical.get(cleaned) or alias_to_canonical.get(re.sub(r"\s+", "", cleaned))


def resolve_canonical_name(raw_name: str) -> str | None:
    """Resolve an exact ingredient name or quantity-stripped phrase via ingredient_mapping.csv."""
    stripped = raw_name.strip()
    if not stripped:
        return None

    direct = _lookup_exact_alias(stripped)
    if direct:
        return direct

    raw_tokens = [tok.strip() for tok in re.split(r"[\s(),/]+", stripped) if tok.strip()]
    tokens = [
        tok
        for tok in raw_tokens
        if not _QUANTITY_NOISE_RE.match(tok) and tok not in _PACKAGING_WORDS
    ]
    if not tokens:
        return None

    joined = " ".join(tokens)
    joined_match = _lookup_exact_alias(joined)
    if joined_match:
        return joined_match

    if len(tokens) == 1:
        return _lookup_exact_alias(tokens[0])

    # Only fall back to single-token alias when quantity/packaging noise was actually stripped.
    if len(tokens) < len(raw_tokens):
        for tok in tokens:
            tok_match = _lookup_exact_alias(tok)
            if tok_match:
                return tok_match

    return None


def _mapping_suggestions(keyword: str) -> tuple[list[str], list[str]]:
    stripped = keyword.strip()
    if not stripped:
        return [], []

    lower = stripped.lower()
    canonical_exact: list[str] = []
    exact_match = resolve_canonical_name(stripped)
    if exact_match:
        canonical_exact.append(exact_match)

    _, rows = _alias_index()
    mapped_related: list[str] = []
    seen = set(canonical_exact)
    for canonical, included in rows:
        if canonical in seen:
            continue
        if lower in canonical.lower() or any(lower in inc.lower() for inc in included):
            seen.add(canonical)
            mapped_related.append(canonical)
            if len(mapped_related) >= 60:
                break

    return canonical_exact, mapped_related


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
    canonical_exact: list[str] | None = None
    mapped_related: list[str] | None = None
    if keyword and keyword.strip():
        canonical_exact, mapped_related = _mapping_suggestions(keyword)

    items, total = ingredient_crud.get_many(
        db, keyword=keyword, category=category, page=page, size=size,
        sort_field=sort_field, descending=descending,
        canonical_exact=canonical_exact, mapped_related=mapped_related,
    )
    return pagination([serialize(item) for item in items], page, size, total)


def list_categories(db: Session) -> list[dict]:
    return [
        {"name": name, "emoji": CATEGORY_EMOJIS.get(name, DEFAULT_EMOJI)}
        for name in ingredient_crud.get_categories(db)
    ]
