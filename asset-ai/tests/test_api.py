"""接口层测试：TestClient + 依赖覆盖，不触网。"""

import json

from fastapi.testclient import TestClient

from app.extractor import LlmConfigError
from app.main import app, get_llm
from tests.test_pipeline import FakeLlm, _ok_json

TEXT = "## 登录\n\n用户名或密码错误时提示「账号或密码错误」。"


def _client_with(llm):
    app.dependency_overrides[get_llm] = lambda: llm
    return TestClient(app)


def teardown_function():
    app.dependency_overrides.clear()


def test_extract_success():
    client = _client_with(FakeLlm([_ok_json()]))
    resp = client.post("/extract", json={"version_id": 1, "file_type": "md", "text": TEXT})
    assert resp.status_code == 200
    body = resp.json()
    assert body["model"] == "fake-model"
    assert body["prompt_version"] == 1
    assert body["requirements"][0]["source_quote"] in TEXT


def test_extract_failure_422():
    client = _client_with(FakeLlm(["坏输出"]))
    resp = client.post("/extract", json={"version_id": 1, "file_type": "md", "text": TEXT})
    assert resp.status_code == 422
    assert "重试耗尽" in resp.json()["message"]


def test_missing_config_503():
    def raise_config():
        raise LlmConfigError("缺少 LLM_BASE_URL / LLM_API_KEY / LLM_MODEL 环境变量")
    app.dependency_overrides[get_llm] = raise_config
    resp = TestClient(app).post("/extract", json={"version_id": 1, "file_type": "md", "text": TEXT})
    assert resp.status_code == 503


def test_health():
    assert TestClient(app).get("/health").json() == {"status": "UP"}
