import unittest

from fastapi.testclient import TestClient
from sqlalchemy import create_engine, event
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.database import Base
from app.dependencies import get_db
from app.main import app
from app.models.fridge_item import FridgeItem
from app.models.ingredient import Ingredient
from app.models.notification import Notification


class IngredientCreateAndAliasTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.engine = create_engine(
            "sqlite://", connect_args={"check_same_thread": False}, poolclass=StaticPool
        )

        @event.listens_for(cls.engine, "connect")
        def enable_foreign_keys(connection, _):
            connection.execute("PRAGMA foreign_keys=ON")

        cls.Session = sessionmaker(bind=cls.engine)
        Base.metadata.create_all(cls.engine)

        def override_db():
            db = cls.Session()
            try:
                yield db
            finally:
                db.close()

        app.dependency_overrides[get_db] = override_db
        cls.client = TestClient(app)

    @classmethod
    def tearDownClass(cls):
        app.dependency_overrides.clear()
        Base.metadata.drop_all(cls.engine)
        cls.engine.dispose()

    def setUp(self):
        with self.Session() as db:
            db.query(Notification).delete()
            db.query(FridgeItem).delete()
            db.query(Ingredient).delete()
            db.add(Ingredient(id=1, name="달걀", category="달걀/유제품", emoji="🥚"))
            db.commit()

    def test_keyword_alias_resolves_gyeran_to_dalgyal(self):
        res = self.client.get("/api/v1/ingredients", params={"keyword": "계란", "size": 1})
        self.assertEqual(res.status_code, 200)
        items = res.json()["data"]["items"]
        self.assertEqual(len(items), 1)
        self.assertEqual(items[0]["id"], 1)
        self.assertEqual(items[0]["name"], "달걀")

    def test_keyword_with_quantity_noise_resolves_to_dalgyal(self):
        res = self.client.get("/api/v1/ingredients", params={"keyword": "계란 30개 한판", "size": 1})
        self.assertEqual(res.status_code, 200)
        items = res.json()["data"]["items"]
        self.assertEqual(len(items), 1)
        self.assertEqual(items[0]["id"], 1)
        self.assertEqual(items[0]["name"], "달걀")

    def test_post_ingredient_creates_custom_and_is_idempotent(self):
        res1 = self.client.post(
            "/api/v1/ingredients",
            json={"name": "프로틴바", "category": "가공식품", "emoji": "🍫"},
        )
        self.assertEqual(res1.status_code, 201)
        created = res1.json()["data"]
        self.assertEqual(created["name"], "프로틴바")
        self.assertEqual(created["category"], "가공식품")
        self.assertEqual(created["emoji"], "🍫")

        res2 = self.client.post(
            "/api/v1/ingredients",
            json={"name": "프로틴바", "category": "기타"},
        )
        self.assertEqual(res2.status_code, 201)
        self.assertEqual(res2.json()["data"]["id"], created["id"])

        fridge_res = self.client.post(
            "/api/v1/fridge-items",
            json={
                "ingredientId": created["id"],
                "quantity": 2,
                "unit": "개",
                "deadline": "2030-12-31T23:59:59",
            },
        )
        self.assertEqual(fridge_res.status_code, 201)
        self.assertEqual(fridge_res.json()["data"]["ingredient"]["id"], created["id"])

    def test_post_ingredient_reuses_canonical_alias(self):
        res = self.client.post("/api/v1/ingredients", json={"name": "계란"})
        self.assertEqual(res.status_code, 201)
        self.assertEqual(res.json()["data"]["id"], 1)
        self.assertEqual(res.json()["data"]["name"], "달걀")


if __name__ == "__main__":
    unittest.main()
