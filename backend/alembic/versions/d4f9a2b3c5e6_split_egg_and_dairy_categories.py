"""split 달걀/유제품 category into 계란 and 유제품 and fix emojis

Revision ID: d4f9a2b3c5e6
Revises: c3e8f1a2b4d5
Create Date: 2026-11-30

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "d4f9a2b3c5e6"
down_revision: Union[str, Sequence[str], None] = "c3e8f1a2b4d5"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.execute(
        sa.text(
            "UPDATE ingredient SET category = '계란', emoji = '🥚' "
            "WHERE category = '달걀/유제품' AND name IN ('달걀', '메추리알')"
        )
    )
    op.execute(
        sa.text(
            "UPDATE ingredient SET category = '유제품', emoji = '🥛' "
            "WHERE category = '달걀/유제품'"
        )
    )
    op.execute(
        sa.text(
            "UPDATE ingredient SET emoji = '🦐' "
            "WHERE category = '해산물류' AND (emoji IS NULL OR emoji = '🍽')"
        )
    )
    op.execute(
        sa.text(
            "UPDATE fridge_item SET category = '계란', emoji = '🥚' "
            "WHERE category = '달걀/유제품' AND name IN ('달걀', '계란', '메추리알')"
        )
    )
    op.execute(
        sa.text(
            "UPDATE fridge_item SET category = '유제품', emoji = '🥛' "
            "WHERE category = '달걀/유제품'"
        )
    )


def downgrade() -> None:
    op.execute(
        sa.text(
            "UPDATE ingredient SET category = '달걀/유제품', emoji = '🥚' "
            "WHERE category IN ('계란', '유제품')"
        )
    )
    op.execute(
        sa.text(
            "UPDATE fridge_item SET category = '달걀/유제품', emoji = '🥚' "
            "WHERE category IN ('계란', '유제품')"
        )
    )
