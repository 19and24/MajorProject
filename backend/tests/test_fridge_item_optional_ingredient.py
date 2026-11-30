import csv
from datetime import datetime, timedelta
from pathlib import Path
import unittest

from fastapi.testclient import TestClient
from sqlalchemy import create_engine, event, func, select
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.database import Base
from app.dependencies import get_db
from app.main import app
from app.models.fridge_item import FridgeItem
from app.models.ingredient import Ingredient
from app.models.notification import Notification


class FridgeItemOptionalIngredientTest(unittest.TestCase):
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
            db.add_all([
                Ingredient(id=1, name="달걀", category="계란", emoji="🥚"),
                Ingredient(id=2, name="그라나파다노", category="유제품", emoji="🥛"),
                Ingredient(id=3, name="대파", category="채소류", emoji="🥬"),
                Ingredient(id=4, name="쪽파", category="채소류", emoji="🥬"),
                Ingredient(id=5, name="양파", category="채소류", emoji="🥬"),
                Ingredient(id=6, name="감말랭이", category="과일류", emoji="🍎"),
            ])
            db.commit()

    def test_post_ingredients_endpoint_not_exposed(self):
        res = self.client.post("/api/v1/ingredients", json={"name": "프로틴바"})
        self.assertEqual(res.status_code, 405)

    def test_keyword_pa_ranks_daepa_and_mapped_above_grana_padano(self):
        res = self.client.get("/api/v1/ingredients", params={"keyword": "파", "size": 10})
        self.assertEqual(res.status_code, 200)
        names = [item["name"] for item in res.json()["data"]["items"]]
        self.assertEqual(names[0], "대파")
        self.assertIn("쪽파", names)
        self.assertIn("양파", names)
        self.assertLess(names.index("쪽파"), names.index("그라나파다노"))
        self.assertLess(names.index("양파"), names.index("그라나파다노"))

    def test_keyword_alias_resolves_gyeran_to_dalgyal(self):
        for kw in ("계란", "계란 30개 한판"):
            res = self.client.get("/api/v1/ingredients", params={"keyword": kw, "size": 3})
            self.assertEqual(res.status_code, 200)
            items = res.json()["data"]["items"]
            self.assertEqual(items[0]["name"], "달걀")

    def test_unlinked_fridge_item_does_not_mutate_ingredient_table(self):
        deadline = (datetime.now() + timedelta(days=2)).strftime("%Y-%m-%dT23:59:59")
        res = self.client.post(
            "/api/v1/fridge-items",
            json={
                "name": "프로틴바",
                "category": "가공식품",
                "emoji": "🍫",
                "quantity": 3,
                "unit": "개",
                "deadline": deadline,
            },
        )
        self.assertEqual(res.status_code, 201)
        created = res.json()["data"]
        self.assertEqual(created["name"], "프로틴바")
        self.assertEqual(created["category"], "가공식품")
        self.assertEqual(created["emoji"], "🍫")
        self.assertIsNone(created["ingredient"])

        with self.Session() as db:
            ing_count = db.scalar(select(func.count()).select_from(Ingredient))
            self.assertEqual(ing_count, 6)

        listed = self.client.get("/api/v1/fridge-items", params={"keyword": "프로틴바"})
        self.assertEqual(listed.status_code, 200)
        self.assertEqual(listed.json()["data"]["totalElements"], 1)

        dash = self.client.get("/api/v1/dashboard")
        self.assertEqual(dash.status_code, 200)
        self.assertEqual(dash.json()["data"]["expiringItems"][0]["ingredientName"], "프로틴바")

        selectable = self.client.get("/api/v1/recommendations/fridge-items")
        self.assertEqual(selectable.status_code, 200)
        row = selectable.json()["data"]["items"][0]
        self.assertEqual(row["ingredient"]["name"], "프로틴바")
        self.assertFalse(row["selectable"])

        notif = self.client.post(
            f"/api/v1/fridge-items/{created['id']}/notifications/default",
            json={"daysBefore": [1], "notifyHour": 9},
        )
        self.assertEqual(notif.status_code, 200)

        notif_list = self.client.get("/api/v1/notifications")
        self.assertEqual(notif_list.status_code, 200)
        self.assertEqual(
            notif_list.json()["data"]["items"][0]["fridgeItem"]["ingredientName"], "프로틴바"
        )

    def test_fridge_item_by_name_links_alias_but_avoids_false_substring_match(self):
        deadline = (datetime.now() + timedelta(days=5)).strftime("%Y-%m-%dT23:59:59")
        res_egg = self.client.post(
            "/api/v1/fridge-items",
            json={"name": "계란", "quantity": 10, "unit": "개", "deadline": deadline},
        )
        self.assertEqual(res_egg.status_code, 201)
        egg_data = res_egg.json()["data"]
        self.assertEqual(egg_data["ingredient"]["id"], 1)
        self.assertEqual(egg_data["ingredient"]["name"], "달걀")
        self.assertEqual(egg_data["name"], "계란")

        # "감" is NOT an alias for "감말랭이" — should stay unlinked instead of mis-linking.
        res_gam = self.client.post(
            "/api/v1/fridge-items",
            json={"name": "감", "category": "과일", "quantity": 2, "unit": "개", "deadline": deadline},
        )
        self.assertEqual(res_gam.status_code, 201)
        gam_data = res_gam.json()["data"]
        self.assertIsNone(gam_data["ingredient"])
        self.assertEqual(gam_data["name"], "감")

    def test_egg_and_dairy_categories_split_in_mapping_csv(self):
        csv_path = Path(__file__).resolve().parents[1] / "data" / "ingredient_mapping.csv"
        with csv_path.open("r", encoding="utf-8-sig", newline="") as f:
            rows = list(csv.DictReader(f))
        by_name = {row["canonical_name"]: row["category"] for row in rows}
        self.assertNotIn("달걀/유제품", set(by_name.values()))
        self.assertEqual(by_name["달걀"], "계란")
        self.assertEqual(by_name["메추리알"], "계란")
        self.assertEqual(by_name["우유"], "유제품")
        self.assertEqual(by_name["치즈"], "유제품")

    def test_patch_fridge_item_updates_metadata_quantity_unit_and_clears_ingredient(self):
        deadline = (datetime.now() + timedelta(days=5)).strftime("%Y-%m-%dT23:59:59")
        created = self.client.post(
            "/api/v1/fridge-items",
            json={"ingredientId": 1, "quantity": 10, "unit": "개", "deadline": deadline},
        )
        self.assertEqual(created.status_code, 201)
        item_id = created.json()["data"]["id"]

        patched = self.client.patch(
            f"/api/v1/fridge-items/{item_id}",
            json={
                "clearIngredient": True,
                "name": "서울우유 1L",
                "category": "유제품",
                "quantity": 2.5,
                "unit": "팩",
                "starred": True,
            },
        )
        self.assertEqual(patched.status_code, 200)
        data = patched.json()["data"]
        self.assertIsNone(data["ingredient"])
        self.assertEqual(data["name"], "서울우유 1L")
        self.assertEqual(data["category"], "유제품")
        self.assertEqual(data["emoji"], "🥛")
        self.assertEqual(data["quantity"], 2.5)
        self.assertEqual(data["unit"], "팩")
        self.assertTrue(data["starred"])


if __name__ == "__main__":
    unittest.main()
