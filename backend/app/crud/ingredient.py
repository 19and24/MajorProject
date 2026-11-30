from sqlalchemy import asc, case, desc, func, select
from sqlalchemy.exc import IntegrityError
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


def create(db: Session, *, name: str, category: str | None, emoji: str | None) -> Ingredient:
    item = Ingredient(name=name, category=category, emoji=emoji)
    db.add(item)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        existing = get_by_name(db, name)
        if existing is not None:
            return existing
        raise
    db.refresh(item)
    return item


def get_many(
    db: Session,
    *,
    keyword: str | None,
    category: str | None,
    page: int,
    size: int,
    sort_field: str,
    descending: bool,
) -> tuple[list[Ingredient], int]:
    query = select(Ingredient)
    if keyword:
        query = query.where(Ingredient.name.contains(keyword))
    if category:
        query = query.where(Ingredient.category == category)

    direction = desc if descending else asc
    order_columns = [direction(SORT_COLUMNS[sort_field]), Ingredient.id.asc()]
    if keyword:
        # Exact name matches should outrank partial matches regardless of the requested sort.
        order_columns.insert(0, case((Ingredient.name == keyword, 0), else_=1))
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
