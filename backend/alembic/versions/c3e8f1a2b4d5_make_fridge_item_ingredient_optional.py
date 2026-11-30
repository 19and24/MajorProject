"""make fridge_item ingredient_id optional and add display metadata

Revision ID: c3e8f1a2b4d5
Revises: 9f6c1d2e4a7b
Create Date: 2026-11-30

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "c3e8f1a2b4d5"
down_revision: Union[str, Sequence[str], None] = "9f6c1d2e4a7b"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.alter_column(
        "fridge_item",
        "ingredient_id",
        existing_type=sa.Integer(),
        nullable=True,
    )
    op.add_column("fridge_item", sa.Column("name", sa.String(length=100), nullable=True))
    op.add_column("fridge_item", sa.Column("category", sa.String(length=120), nullable=True))
    op.add_column("fridge_item", sa.Column("emoji", sa.String(length=20), nullable=True))


def downgrade() -> None:
    op.drop_column("fridge_item", "emoji")
    op.drop_column("fridge_item", "category")
    op.drop_column("fridge_item", "name")
    op.alter_column(
        "fridge_item",
        "ingredient_id",
        existing_type=sa.Integer(),
        nullable=False,
    )
