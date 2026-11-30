"""add notification is_read and make fridge_item_id nullable

Revision ID: f6b2c3d4e5a7
Revises: e5a1b2c3d4f6
Create Date: 2026-11-30

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "f6b2c3d4e5a7"
down_revision: Union[str, Sequence[str], None] = "e5a1b2c3d4f6"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.add_column(
        "notification",
        sa.Column("is_read", sa.Boolean(), nullable=False, server_default=sa.text("0")),
    )
    op.alter_column(
        "notification",
        "fridge_item_id",
        existing_type=sa.Integer(),
        nullable=True,
    )


def downgrade() -> None:
    op.alter_column(
        "notification",
        "fridge_item_id",
        existing_type=sa.Integer(),
        nullable=False,
    )
    op.drop_column("notification", "is_read")
