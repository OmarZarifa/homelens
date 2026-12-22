from datetime import datetime, timezone
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app import __version__
from app.config import Settings, get_settings
from app.database import Database
from app.models import HealthResponse
from app.routers.auth import router as auth_router
from app.routers.categories import router as categories_router
from app.routers.media import router as media_router
from app.routers.web import router as web_router


def create_app(settings: Settings | None = None) -> FastAPI:
    cfg = settings or get_settings()
    cfg.storage_dir.mkdir(parents=True, exist_ok=True)
    db = Database(cfg.db_path)

    app = FastAPI(
        title="HomeLens Home Server",
        version=__version__,
        description="Self-hosted lossless media receiver for HomeLens Android.",
    )
    app.state.settings = cfg
    app.state.db = db

    app.add_middleware(
        CORSMiddleware,
        allow_origins=["*"],
        allow_credentials=False,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    @app.get("/api/v1/health", response_model=HealthResponse, tags=["health"])
    def health() -> HealthResponse:
        return HealthResponse(
            status="ok",
            service="homelens-server",
            version=__version__,
            timestamp=datetime.now(timezone.utc),
        )

    app.include_router(auth_router)
    app.include_router(categories_router)
    app.include_router(media_router)
    app.include_router(web_router)

    return app


app = create_app()
