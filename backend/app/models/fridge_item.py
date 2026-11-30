from datetime import datetime
from decimal import Decimal

from sqlalchemy import Boolean, DateTime, DECIMAL, ForeignKey, String
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.database import Base


class FridgeItem(Base):
    __tablename__ = "fridge_item"

    id: Mapped[int] = mapped_column(
        primary_key=True,
        autoincrement=True,
    )

    ingredient_id: Mapped[int | None] = mapped_column(
        ForeignKey("ingredient.id"),
        nullable=True,
    )

    name: Mapped[str | None] = mapped_column(
        String(100),
        nullable=True,
    )

    category: Mapped[str | None] = mapped_column(
        String(120),
        nullable=True,
    )

    emoji: Mapped[str | None] = mapped_column(
        String(20),
        nullable=True,
    )

    quantity: Mapped[Decimal] = mapped_column(
        DECIMAL(10, 2),
        nullable=False,
    )

    unit: Mapped[str] = mapped_column(
        String(30),
        nullable=False,
    )

    deadline: Mapped[datetime | None] = mapped_column(
        DateTime,
        nullable=False,
    )

    starred: Mapped[bool] = mapped_column(
        Boolean,
        default=False,
    )

    created_at: Mapped[datetime] = mapped_column(
        DateTime,
        default=datetime.now,
        nullable=False,
    )

    updated_at: Mapped[datetime] = mapped_column(
        DateTime,
        default=datetime.now,
        onupdate=datetime.now,
        nullable=False,
    )

    ingredient = relationship("Ingredient", back_populates="fridge_items")
    notifications = relationship(
        "Notification",
        back_populates="fridge_item",
        cascade="all, delete-orphan",
        passive_deletes=True,
    )

    @property
    def display_name(self) -> str:
        return self.name or (self.ingredient.name if self.ingredient is not None else "")

    @property
    def display_category(self) -> str | None:
        return self.category or (self.ingredient.category if self.ingredient is not None else None)

    @property
    def display_emoji(self) -> str | None:
        return self.emoji or (self.ingredient.emoji if self.ingredient is not None else None)
