from sqlalchemy import asc, case, desc, func, or_, select
from sqlalchemy.orm import Session

from app.models.ingredient import Ingredient


SORT_COLUMNS = {
    "id": Ingredient.id,
    "name": Ingredient.name,
    "category": Ingredient.category,
}


def get(db: Session, ingredient_id: int) -> Ingredient | None:
    return db.get(Ingredient, ingredient_id)


def get_by_name(db: Session, name: str) -> Ingredient | None:
    return db.scalar(select(Ingredient).where(Ingredient.name == name))


def get_many(
    db: Session,
    *,
    keyword: str | None,
    category: str | None,
    page: int,
    size: int,
    sort_field: str,
    descending: bool,
    canonical_exact: list[str] | None = None,
    mapped_related: list[str] | None = None,
) -> tuple[list[Ingredient], int]:
    query = select(Ingredient)
    if keyword:
        extra_names = list(dict.fromkeys([*(canonical_exact or []), *(mapped_related or [])]))
        if extra_names:
            query = query.where(
                or_(Ingredient.name.contains(keyword), Ingredient.name.in_(extra_names))
            )
        else:
            query = query.where(Ingredient.name.contains(keyword))
    if category:
        query = query.where(Ingredient.category == category)

    direction = desc if descending else asc
    order_columns = [direction(SORT_COLUMNS[sort_field]), Ingredient.id.asc()]
    if keyword:
        whens: list[tuple] = [(Ingredient.name == keyword, 0)]
        if canonical_exact:
            whens.append((Ingredient.name.in_(canonical_exact), 1))
        whens.append(
            (or_(Ingredient.name.endswith(keyword), Ingredient.name.startswith(keyword)), 2)
        )
        if mapped_related:
            whens.append((Ingredient.name.in_(mapped_related), 3))
        priority_expr = case(*whens, else_=4)
        order_columns = [priority_expr, func.length(Ingredient.name).asc(), *order_columns]

    query = query.order_by(*order_columns)
    total = db.scalar(select(func.count()).select_from(query.order_by(None).subquery())) or 0
    items = list(db.scalars(query.offset((page - 1) * size).limit(size)).all())
    return items, total


def get_categories(db: Session) -> list[str]:
    query = (
        select(Ingredient.category)
        .where(Ingredient.category.is_not(None))
        .distinct()
        .order_by(Ingredient.category)
    )
    return list(db.scalars(query).all())
