import json
import unittest
from datetime import datetime, timedelta
from unittest.mock import MagicMock, patch

import httpx
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, event
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.database import Base
from app.dependencies import get_db
from app.main import app
from app.models.fridge_item import FridgeItem
from app.models.ingredient import Ingredient
from app.models.recipe import Recipe
from app.models.recipe_ingredient import RecipeIngredient
from app.services import ai_recommendation


def _sample_candidate(recipe_id: int, title: str, score: float) -> dict:
    return {
        "recipe": {
            "id": recipe_id,
            "title": title,
            "imageUrl": None,
            "method": "끓이기",
            "type": "국",
            "portion": "1인분",
            "cooktime": "15분",
        },
        "score": score,
        "matchRate": score,
        "expiringTargeted": recipe_id == 2,
        "recommendationReason": "기존 추천 사유",
        "ingredients": [
            {
                "ingredientId": 12,
                "name": "대파",
                "originalName": "대파 흰부분",
                "amount": "20g",
                "ownershipStatus": "EXPIRING" if recipe_id == 2 else "AVAILABLE",
                "fridgeItemId": 100,
            },
            {
                "ingredientId": 40,
                "name": "국간장",
                "originalName": "조선간장",
                "amount": "1큰술",
                "ownershipStatus": "MISSING",
                "fridgeItemId": None,
            },
        ],
        "externalSearch": {"provider": "10000recipe", "url": "https://example.com"},
    }


def _mock_gemini_response(payload_dict: dict, *, status_code: int = 200, raw_text: str | None = None):
    response = MagicMock()
    response.status_code = status_code
    text = raw_text if raw_text is not None else json.dumps(payload_dict, ensure_ascii=False)
    response.json.return_value = {
        "candidates": [{"content": {"parts": [{"text": text}]}}]
    }
    return response


class AiRecommendationUnitTest(unittest.TestCase):
    def setUp(self):
        self.selected_items = [
            {
                "name": "대파",
                "category": "채소",
                "quantity": 1.0,
                "unit": "단",
                "status": "EXPIRING",
                "daysUntilDeadline": 1,
            }
        ]
        self.candidates = [
            _sample_candidate(1, "대파볶음", 0.8),
            _sample_candidate(2, "대파 계란국", 0.6),
            _sample_candidate(3, "대파전", 0.5),
        ]

    @patch("app.services.ai_recommendation.httpx.Client")
    @patch.object(ai_recommendation.settings, "GEMINI_API_KEY", None)
    def test_returns_none_when_api_key_missing(self, mock_client_cls):
        result = ai_recommendation.rerank_recipes(
            selected_items=self.selected_items,
            candidates=self.candidates,
            prioritize_expiring=True,
            limit=3,
        )
        self.assertIsNone(result)
        mock_client_cls.assert_not_called()

    @patch("app.services.ai_recommendation.httpx.Client")
    @patch.object(ai_recommendation.settings, "GEMINI_API_KEY", "test-key")
    def test_reranks_candidates_updates_score_and_reason_and_strips_code_fence(self, mock_client_cls):
        mock_client = mock_client_cls.return_value.__enter__.return_value
        fenced = (
            "```json\n"
            + json.dumps({
                "rankings": [
                    {"recipeId": 2, "score": 1.25, "reason": "임박한 대파를 바로 소진할 수 있어요."},
                    {"recipeId": 1, "score": -0.2, "reason": "  기본 양념만 있으면 바로 만들 수 있어요.  "},
                ]
            }, ensure_ascii=False)
            + "\n```"
        )
        mock_client.post.return_value = _mock_gemini_response({}, raw_text=fenced)

        result = ai_recommendation.rerank_recipes(
            selected_items=self.selected_items,
            candidates=self.candidates,
            prioritize_expiring=True,
            limit=2,
        )

        self.assertIsNotNone(result)
        assert result is not None
        self.assertEqual([r["recipe"]["id"] for r in result], [2, 1])
        self.assertEqual(result[0]["score"], 1.0)
        self.assertEqual(result[0]["recommendationReason"], "임박한 대파를 바로 소진할 수 있어요.")
        self.assertEqual(result[1]["score"], 0.0)
        self.assertEqual(result[1]["recommendationReason"], "기본 양념만 있으면 바로 만들 수 있어요.")

    @patch("app.services.ai_recommendation.httpx.Client")
    @patch.object(ai_recommendation.settings, "GEMINI_API_KEY", "test-key")
    def test_drops_hallucinated_and_duplicate_ids_and_pads_remaining(self, mock_client_cls):
        mock_client = mock_client_cls.return_value.__enter__.return_value
        mock_client.post.return_value = _mock_gemini_response({
            "rankings": [
                {"recipeId": 999, "score": 0.99, "reason": "없는 레시피"},
                {"recipeId": True, "score": 0.99, "reason": "불리언 ID"},
                {"recipeId": 3, "score": 0.88, "reason": "대파전 추천"},
                {"recipeId": 3, "score": 0.11, "reason": "중복 ID"},
            ]
        })

        result = ai_recommendation.rerank_recipes(
            selected_items=self.selected_items,
            candidates=self.candidates,
            prioritize_expiring=True,
            limit=3,
        )

        self.assertIsNotNone(result)
        assert result is not None
        self.assertEqual([r["recipe"]["id"] for r in result], [3, 1, 2])
        self.assertEqual(result[0]["recommendationReason"], "대파전 추천")
        self.assertEqual(result[1]["recommendationReason"], "기존 추천 사유")

    @patch("app.services.ai_recommendation.httpx.Client")
    @patch.object(ai_recommendation.settings, "GEMINI_API_KEY", "test-key")
    def test_falls_back_on_timeout_http_500_and_malformed_json(self, mock_client_cls):
        mock_client = mock_client_cls.return_value.__enter__.return_value

        mock_client.post.side_effect = httpx.ReadTimeout("timed out")
        self.assertIsNone(
            ai_recommendation.rerank_recipes(
                selected_items=self.selected_items,
                candidates=self.candidates,
                prioritize_expiring=True,
                limit=3,
            )
        )

        mock_client.post.side_effect = None
        mock_client.post.return_value = _mock_gemini_response({}, status_code=500)
        self.assertIsNone(
            ai_recommendation.rerank_recipes(
                selected_items=self.selected_items,
                candidates=self.candidates,
                prioritize_expiring=True,
                limit=3,
            )
        )

        mock_client.post.return_value = _mock_gemini_response({}, raw_text="not valid json")
        self.assertIsNone(
            ai_recommendation.rerank_recipes(
                selected_items=self.selected_items,
                candidates=self.candidates,
                prioritize_expiring=True,
                limit=3,
            )
        )

    @patch("app.services.ai_recommendation.httpx.Client")
    @patch.object(ai_recommendation.settings, "GEMINI_API_KEY", "test-key")
    def test_prompt_includes_original_name_and_expiring_metadata(self, mock_client_cls):
        mock_client = mock_client_cls.return_value.__enter__.return_value
        mock_client.post.return_value = _mock_gemini_response({
            "rankings": [{"recipeId": 2, "score": 0.9, "reason": "ok"}]
        })

        ai_recommendation.rerank_recipes(
            selected_items=self.selected_items,
            candidates=self.candidates,
            prioritize_expiring=True,
            limit=2,
        )

        sent_json = mock_client.post.call_args.kwargs["json"]
        prompt_text = sent_json["contents"][0]["parts"][0]["text"]
        self.assertIn("대파 흰부분", prompt_text)
        self.assertIn("조선간장", prompt_text)
        self.assertIn("daysUntilDeadline", prompt_text)
        self.assertIn("EXPIRING", prompt_text)


class AiRecommendationEndpointTest(unittest.TestCase):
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
        now = datetime.now()
        with self.Session() as db:
            db.query(RecipeIngredient).delete()
            db.query(Recipe).delete()
            db.query(FridgeItem).delete()
            db.query(Ingredient).delete()

            onion = Ingredient(id=1, name="대파", category="채소", emoji="🌱")
            egg = Ingredient(id=2, name="계란", category="계란", emoji="🥚")
            db.add_all([onion, egg])
            db.flush()

            r1 = Recipe(
                id=10,
                title="대파 계란찜",
                method="찜",
                ingredient_acto="기타",
                type="반찬",
                ingredient_all="대파 10g, 계란 2개",
                portion="1인분",
                cooktime="10분",
            )
            r2 = Recipe(
                id=20,
                title="대파볶음",
                method="볶음",
                ingredient_acto="기타",
                type="반찬",
                ingredient_all="송송 썬 대파 20g",
                portion="1인분",
                cooktime="5분",
            )
            db.add_all([r1, r2])
            db.flush()

            db.add_all([
                RecipeIngredient(recipe_id=10, ingredient_id=1, original_name="대파", amount="10g"),
                RecipeIngredient(recipe_id=10, ingredient_id=2, original_name="계란", amount="2개"),
                RecipeIngredient(recipe_id=20, ingredient_id=1, original_name="송송 썬 대파", amount="20g"),
            ])

            fi = FridgeItem(
                id=50,
                ingredient_id=1,
                quantity=1.0,
                unit="단",
                deadline=now + timedelta(days=1),
                starred=False,
            )
            db.add(fi)
            db.commit()

    def test_recommend_recipes_endpoint_returns_ai_ranked_and_fallback_modes(self):
        with patch("app.services.ai_recommendation.rerank_recipes") as mock_rerank:
            def fake_rerank(*, selected_items, candidates, prioritize_expiring, limit):
                reversed_copy = [dict(c) for c in reversed(candidates)]
                reversed_copy[0]["recommendationReason"] = "AI가 선정한 1순위 레시피"
                return reversed_copy[:limit]

            mock_rerank.side_effect = fake_rerank
            res = self.client.post(
                "/api/v1/recommendations/recipes",
                json={"selectedFridgeItemIds": [50], "limit": 5},
            )
            self.assertEqual(res.status_code, 200)
            data = res.json()["data"]
            self.assertEqual(data["recommendationMode"], "AI_RANKED")
            self.assertEqual(data["recommendations"][0]["recommendationReason"], "AI가 선정한 1순위 레시피")

        with patch("app.services.ai_recommendation.rerank_recipes", return_value=None):
            res = self.client.post(
                "/api/v1/recommendations/recipes",
                json={"selectedFridgeItemIds": [50], "limit": 5},
            )
            self.assertEqual(res.status_code, 200)
            data = res.json()["data"]
            self.assertEqual(data["recommendationMode"], "RULE_BASED_FALLBACK")
            self.assertEqual(len(data["recommendations"]), 2)


if __name__ == "__main__":
    unittest.main()
