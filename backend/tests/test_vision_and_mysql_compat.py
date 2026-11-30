import asyncio
import json
import unittest
from datetime import datetime, timedelta
from unittest.mock import AsyncMock, MagicMock, patch

from fastapi import HTTPException
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, event
from sqlalchemy.dialects import mysql
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.crud import recommendation as recommendation_crud
from app.database import Base
from app.main import app
from app.models.fridge_item import FridgeItem
from app.models.ingredient import Ingredient
from app.services import vision_scan


class MysqlNullsLastCompatTest(unittest.TestCase):
    def test_get_fridge_items_sql_does_not_emit_nulls_last_for_mysql(self):
        captured = []

        class FakeSession:
            def scalars(self, query):
                captured.append(query)
                res = MagicMock()
                res.unique.return_value.all.return_value = []
                return res

        recommendation_crud.get_fridge_items(
            FakeSession(), starred=None, category=None, include_expired=True
        )
        self.assertEqual(len(captured), 1)
        compiled = str(captured[0].compile(dialect=mysql.dialect()))
        self.assertNotIn("NULLS LAST", compiled.upper())

    def test_get_fridge_items_orders_deadlines_ascending(self):
        engine = create_engine(
            "sqlite://", connect_args={"check_same_thread": False}, poolclass=StaticPool
        )

        @event.listens_for(engine, "connect")
        def enable_foreign_keys(connection, _):
            connection.execute("PRAGMA foreign_keys=ON")

        Session = sessionmaker(bind=engine)
        Base.metadata.create_all(engine)

        now = datetime.now()
        try:
            with Session() as db:
                ing = Ingredient(id=1, name="우유", category="유제품", emoji="🥛")
                db.add(ing)
                db.flush()
                db.add_all([
                    FridgeItem(id=10, ingredient_id=1, quantity=1.0, unit="개", deadline=now + timedelta(days=10)),
                    FridgeItem(id=11, ingredient_id=1, quantity=1.0, unit="개", deadline=now + timedelta(days=5)),
                    FridgeItem(id=12, ingredient_id=1, quantity=1.0, unit="개", deadline=now + timedelta(days=1)),
                ])
                db.commit()

                items = recommendation_crud.get_fridge_items(
                    db, starred=None, category=None, include_expired=True
                )
                self.assertEqual([item.id for item in items], [12, 11, 10])
        finally:
            Base.metadata.drop_all(engine)
            engine.dispose()


def _mock_async_gemini_response(*, status_code: int = 200, json_value=None, json_exc: Exception | None = None):
    resp = MagicMock()
    resp.status_code = status_code
    if json_exc is not None:
        resp.json.side_effect = json_exc
    else:
        resp.json.return_value = json_value
    return resp


class VisionScanHardeningTest(unittest.TestCase):
    @patch.object(vision_scan.settings, "GEMINI_API_KEY", None)
    def test_missing_api_key_returns_503_not_500(self):
        with self.assertRaises(HTTPException) as ctx:
            asyncio.run(vision_scan.scan_image(b"fake-bytes", "image/jpeg"))
        self.assertEqual(ctx.exception.status_code, 503)
        self.assertEqual(ctx.exception.detail["errorCode"], "VISION_NOT_CONFIGURED")

    @patch("app.services.vision_scan.httpx.AsyncClient")
    @patch.object(vision_scan.settings, "GEMINI_API_KEY", "test-key")
    def test_handles_malformed_gemini_responses_without_500(self, mock_client_cls):
        mock_client = mock_client_cls.return_value.__aenter__.return_value

        # 1. Non-JSON response body
        mock_client.post = AsyncMock(
            return_value=_mock_async_gemini_response(json_exc=ValueError("bad json"))
        )
        with self.assertRaises(HTTPException) as ctx:
            asyncio.run(vision_scan.scan_image(b"img", "image/jpeg"))
        self.assertEqual(ctx.exception.status_code, 502)
        self.assertEqual(ctx.exception.detail["errorCode"], "VISION_PARSE_FAILED")

        # 2. JSON list instead of object
        mock_client.post = AsyncMock(
            return_value=_mock_async_gemini_response(
                json_value={"candidates": [{"content": {"parts": [{"text": "[]"}]}}]}
            )
        )
        with self.assertRaises(HTTPException) as ctx2:
            asyncio.run(vision_scan.scan_image(b"img", "image/jpeg"))
        self.assertEqual(ctx2.exception.status_code, 502)

        # 3. {"items": null} -> empty list safely
        mock_client.post = AsyncMock(
            return_value=_mock_async_gemini_response(
                json_value={"candidates": [{"content": {"parts": [{"text": "{\"items\": null}"}]}}]}
            )
        )
        self.assertEqual(asyncio.run(vision_scan.scan_image(b"img", "image/jpeg")), [])

        # 4. Mixed valid/invalid item fields -> normalized without crashing
        mixed = {
            "items": [
                "not-a-dict",
                {
                    "name": "우유",
                    "category": "유제품",
                    "emoji": "🥛",
                    "confidence": "95%",
                    "expiry_days": -3,
                },
                {
                    "name": "계란",
                    "category": "계란",
                    "emoji": None,
                    "confidence": "high",
                    "expiry_days": True,
                },
            ]
        }
        mock_client.post = AsyncMock(
            return_value=_mock_async_gemini_response(
                json_value={"candidates": [{"content": {"parts": [{"text": json.dumps(mixed)}]}}]}
            )
        )
        parsed = asyncio.run(vision_scan.scan_image(b"img", "image/jpeg"))
        self.assertEqual(len(parsed), 2)
        self.assertEqual(parsed[0]["confidence"], 95)
        self.assertEqual(parsed[0]["expiry_days"], 7)  # fallback to 유제품 default
        self.assertEqual(parsed[1]["confidence"], 70)  # fallback default
        self.assertEqual(parsed[1]["expiry_days"], 21)  # fallback to 계란 default (True ignored)

    @patch("app.routers.vision.vision_service.scan_image", new_callable=AsyncMock)
    def test_router_normalizes_image_jpg_and_charset_mime(self, mock_scan):
        mock_scan.return_value = [
            {"name": "우유", "category": "유제품", "emoji": "🥛", "confidence": 90, "expiry_days": 7}
        ]
        client = TestClient(app)

        res1 = client.post(
            "/api/v1/vision/scan",
            files={"image": ("photo.jpg", b"1234", "image/jpg")},
        )
        self.assertEqual(res1.status_code, 200)
        mock_scan.assert_awaited_with(b"1234", "image/jpeg")

        res2 = client.post(
            "/api/v1/vision/scan",
            files={"image": ("photo.jpg", b"5678", "IMAGE/JPEG; charset=utf-8")},
        )
        self.assertEqual(res2.status_code, 200)
        mock_scan.assert_awaited_with(b"5678", "image/jpeg")

    @patch("app.services.vision_scan.httpx.AsyncClient")
    @patch.object(vision_scan.settings, "GEMINI_API_KEY", "test-key")
    def test_explicit_expiry_date_and_zero_day_fallback(self, mock_client_cls):
        mock_client = mock_client_cls.return_value.__aenter__.return_value
        today_kst = datetime.now(vision_scan.KST).date()
        future_date = today_kst + timedelta(days=12)
        past_date = today_kst - timedelta(days=5)

        payload = {
            "items": [
                {
                    "name": "서울우유",
                    "category": "유제품",
                    "emoji": "🥛",
                    "confidence": 94,
                    "expiry_date": future_date.strftime("%y.%m.%d"),
                    "expiry_days": 99,  # server recalculates exact delta from expiry_date
                },
                {
                    "name": "삼겹살",
                    "category": "육류",
                    "emoji": "🥩",
                    "confidence": 75,
                    "expiry_date": None,
                    "expiry_days": 0,  # 0 must fall back to 육류 default (3), not today
                },
                {
                    "name": "두부",
                    "category": "두부/콩",
                    "emoji": "🫘",
                    "confidence": 80,
                    "expiry_date": past_date.isoformat(),  # misread MFG date -> fallback (5)
                    "expiry_days": 0,
                },
            ]
        }
        mock_client.post = AsyncMock(
            return_value=_mock_async_gemini_response(
                json_value={"candidates": [{"content": {"parts": [{"text": json.dumps(payload)}]}}]}
            )
        )
        parsed = asyncio.run(vision_scan.scan_image(b"img", "image/jpeg"))
        self.assertEqual(len(parsed), 3)
        self.assertEqual(parsed[0]["expiry_days"], 12)
        self.assertEqual(parsed[1]["expiry_days"], 3)
        self.assertEqual(parsed[2]["expiry_days"], 5)


if __name__ == "__main__":
    unittest.main()
