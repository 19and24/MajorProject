from pydantic import BaseModel, Field


class IngredientCreate(BaseModel):
    name: str = Field(min_length=1, max_length=100)
    category: str | None = Field(default="기타", max_length=120)
    emoji: str | None = Field(default=None, max_length=20)
