import os
import unittest
from unittest.mock import patch

from pydantic import ValidationError
from sqlalchemy import URL

from app.config import Settings


class SettingsDatabasePriorityTest(unittest.TestCase):
    def test_split_database_settings_take_precedence_over_database_url(self):
        env = {
            "DATABASE_URL": "mysql+pymysql://old_user:old_pass@old-host:3306/old_db",
            "DATABASE_HOST": "new-host.example.com",
            "DATABASE_PORT": "4000",
            "DATABASE_NAME": "fridge_db",
            "DATABASE_USER": "new_user",
            "DATABASE_PASSWORD": "new_password",
        }
        with patch.dict(os.environ, env, clear=True):
            settings = Settings(_env_file=None)  # type: ignore[call-arg]

        self.assertIsInstance(settings.database_url, URL)
        assert isinstance(settings.database_url, URL)
        self.assertEqual(settings.database_url.host, "new-host.example.com")
        self.assertEqual(settings.database_url.username, "new_user")
        self.assertEqual(settings.database_url.database, "fridge_db")
        self.assertIn("new-host.example.com", settings.database_url_string)

    def test_database_url_fallback_when_split_settings_missing(self):
        with patch.dict(os.environ, {"DATABASE_URL": "sqlite:///./test.db"}, clear=True):
            settings = Settings(_env_file=None)  # type: ignore[call-arg]

        self.assertEqual(settings.database_url, "sqlite:///./test.db")
        self.assertEqual(settings.database_url_string, "sqlite:///./test.db")

    def test_raises_when_no_database_settings_provided(self):
        with patch.dict(os.environ, {}, clear=True):
            with self.assertRaises(ValidationError):
                Settings(_env_file=None)  # type: ignore[call-arg]


if __name__ == "__main__":
    unittest.main()
