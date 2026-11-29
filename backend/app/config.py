from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict
from sqlalchemy import URL


class Settings(BaseSettings):
    DATABASE_URL: str | None = None
    DATABASE_HOST: str | None = None
    DATABASE_PORT: int = 4000
    DATABASE_NAME: str | None = None
    DATABASE_USER: str | None = None
    DATABASE_PASSWORD: str | None = None
    DATABASE_SSL_CA: str | None = None
    GEMINI_API_KEY: str | None = None
    GEMINI_MODEL: str = "gemini-3.5-flash-lite"

    model_config = SettingsConfigDict(
        env_file=".env",
        extra="ignore",
    )

    @property
    def _has_split_database_settings(self) -> bool:
        return all(
            [self.DATABASE_HOST, self.DATABASE_NAME, self.DATABASE_USER, self.DATABASE_PASSWORD]
        )

    @model_validator(mode="after")
    def validate_database_settings(self) -> "Settings":
        if not self.DATABASE_URL and not self._has_split_database_settings:
            raise ValueError(
                "Either DATABASE_URL or DATABASE_HOST/DATABASE_NAME/DATABASE_USER/DATABASE_PASSWORD must be set."
            )
        return self

    @property
    def database_url(self) -> URL | str:
        if self._has_split_database_settings:
            query = {
                "ssl_verify_cert": "true",
                "ssl_verify_identity": "true",
            }
            if self.DATABASE_SSL_CA:
                query["ssl_ca"] = self.DATABASE_SSL_CA

            return URL.create(
                drivername="mysql+pymysql",
                username=self.DATABASE_USER,
                password=self.DATABASE_PASSWORD,
                host=self.DATABASE_HOST,
                port=self.DATABASE_PORT,
                database=self.DATABASE_NAME,
                query=query,
            )

        assert self.DATABASE_URL is not None
        return self.DATABASE_URL

    @property
    def database_url_string(self) -> str:
        url = self.database_url
        if isinstance(url, URL):
            return url.render_as_string(hide_password=False)
        return url


settings = Settings()  # type: ignore