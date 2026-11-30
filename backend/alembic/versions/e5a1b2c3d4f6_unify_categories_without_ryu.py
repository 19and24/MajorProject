"""unify ingredient and fridge_item categories without ~류 suffix

Revision ID: e5a1b2c3d4f6
Revises: d4f9a2b3c5e6
Create Date: 2026-11-30

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "e5a1b2c3d4f6"
down_revision: Union[str, Sequence[str], None] = "d4f9a2b3c5e6"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


_CATEGORY_UPDATES: list[tuple[str, tuple[str, ...]]] = [
    ("채소", ("채소류", "버섯류", "향신료/허브")),
    ("과일", ("과일류",)),
    ("육류", ("돼지고기", "소고기", "닭고기")),
    ("해산물", ("해산물류", "해물류", "건어물류")),
    ("두부/콩", ("두부/콩류", "콩/견과류")),
    ("곡물/면", ("곡류/면/가루", "곡류", "밀가루", "쌀")),
    ("가공식품", ("가공식품류", "냉동식품")),
    ("김치/반찬", ("김치/절임류",)),
    ("음료", ("음료/주류",)),
]


def upgrade() -> None:
    for table in ("ingredient", "fridge_item"):
        for target, sources in _CATEGORY_UPDATES:
            op.execute(
                sa.text(
                    f"UPDATE {table} SET category = :target WHERE category IN :sources"
                ).bindparams(
                    sa.bindparam("target", target),
                    sa.bindparam("sources", list(sources), expanding=True),
                )
            )
        op.execute(
            sa.text(
                f"UPDATE {table} SET emoji = '🍲' WHERE category = '김치/반찬'"
            )
        )
        op.execute(
            sa.text(
                f"UPDATE {table} SET emoji = '🦐' "
                "WHERE category = '해산물' AND (emoji IS NULL OR emoji = '🍽')"
            )
        )


def downgrade() -> None:
    pass
