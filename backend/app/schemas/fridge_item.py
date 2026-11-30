from datetime import datetime
from decimal import Decimal

from pydantic import BaseModel, ConfigDict, Field, model_validator


class FridgeItemCreate(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    ingredient_id: int | None = Field(default=None, alias="ingredientId", gt=0)
    name: str | None = Field(default=None, max_length=100)
    category: str | None = Field(default=None, max_length=120)
    emoji: str | None = Field(default=None, max_length=20)
    quantity: Decimal = Field(gt=0)
    unit: str = Field(min_length=1, max_length=30)
    deadline: datetime | None = None
    starred: bool = False

    @model_validator(mode="after")
    def validate_identity(self) -> "FridgeItemCreate":
        if self.ingredient_id is None and not (self.name and self.name.strip()):
            raise ValueError("ingredientId 또는 name 중 하나는 필수입니다.")
        return self


class FridgeItemUpdate(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    ingredient_id: int | None = Field(default=None, alias="ingredientId", gt=0)
    clear_ingredient: bool = Field(default=False, alias="clearIngredient")
    name: str | None = Field(default=None, max_length=100)
    category: str | None = Field(default=None, max_length=120)
    emoji: str | None = Field(default=None, max_length=20)
    quantity: Decimal | None = Field(default=None, gt=0)
    unit: str | None = Field(default=None, min_length=1, max_length=30)
    deadline: datetime | None = None
    starred: bool | None = None


class FridgeItemStarUpdate(BaseModel):
    starred: bool


class FridgeItemConsume(BaseModel):
    quantity: Decimal = Field(gt=0)
