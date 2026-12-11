import os
from dataclasses import dataclass


@dataclass
class Config:
    statpal_key: str = ""
    family_code: str = ""
    # FCM szolgáltatásfiók (JSON fájl útvonala, vagy maga a JSON a FCM_SERVICE_ACCOUNT_JSON változóban)
    fcm_service_account_file: str = ""
    fcm_service_account_json: str = ""
    db_path: str = "tippserver.db"
    poll_seconds: int = 20          # ha van követett élő meccs
    idle_poll_seconds: int = 120    # ha nincs
    statpal_base: str = "https://statpal.io/api/v2/soccer"
    run_worker: bool = True
    proxy_enabled: bool = True
    proxy_daily_limit: int = 0      # 0 = nincs plafon
    proxy_cache_mb: int = 100
    oddsio_key: str = ""

    @staticmethod
    def from_env() -> "Config":
        e = os.environ.get
        return Config(
            statpal_key=e("STATPAL_KEY", ""),
            family_code=e("FAMILY_CODE", ""),
            fcm_service_account_file=e("FCM_SERVICE_ACCOUNT_FILE", ""),
            fcm_service_account_json=e("FCM_SERVICE_ACCOUNT_JSON", ""),
            db_path=e("DB_PATH", "tippserver.db"),
            poll_seconds=int(e("POLL_SECONDS", "20")),
            idle_poll_seconds=int(e("IDLE_POLL_SECONDS", "120")),
            statpal_base=e("STATPAL_BASE", "https://statpal.io/api/v2/soccer"),
            run_worker=e("RUN_WORKER", "1") != "0",
            proxy_enabled=e("PROXY_ENABLED", "1") != "0",
            proxy_daily_limit=int(e("PROXY_DAILY_LIMIT", "0")),
            proxy_cache_mb=int(e("PROXY_CACHE_MB", "100")),
            oddsio_key=e("ODDSAPIIO_KEY", ""),
        )
