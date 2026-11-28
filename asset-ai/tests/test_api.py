"""接口层测试：TestClient + 依赖覆盖，不触网。"""

import json

from fastapi.testclient import TestClient

from app.extractor import LlmConfigError
from app.main import app, get_llm
from tests.test_pipeline import FakeLlm, _ok_json

TEXT = "## 登录\n\n用户名或密码错误时提示「账号或密码错误」。"


def _client_with(llm):
    """用依赖覆盖把真实 LLM 换成 mock，构造不触网的 TestClient。"""
    app.dependency_overrides[get_llm] = lambda: llm
    return TestClient(app)


def teardown_function():
    """每条用例后清理依赖覆盖，避免 mock 泄漏到其他用例。"""
    app.dependency_overrides.clear()


def test_extract_success():
    """200：返回体含模型 / 提示词版本，引文可在原文中找到。"""
    client = _client_with(FakeLlm([_ok_json()]))
    resp = client.post("/extract", json={"version_id": 1, "file_type": "md", "text": TEXT})
    assert resp.status_code == 200
    body = resp.json()
    assert body["model"] == "fake-model"
    assert body["prompt_version"] == 1
    assert body["requirements"][0]["source_quote"] in TEXT


def test_extract_failure_422():
    """管道整体失败转 422，message 携带失败原因供 Java 落 FAILED 记录。"""
    client = _client_with(FakeLlm(["坏输出"]))
    resp = client.post("/extract", json={"version_id": 1, "file_type": "md", "text": TEXT})
    assert resp.status_code == 422
    assert "重试耗尽" in resp.json()["message"]


def test_missing_config_503():
    """LLM 配置缺失转 503，不进入管道。"""
    def raise_config():
        """模拟环境变量缺失：依赖装配阶段即抛 LlmConfigError。"""
        raise LlmConfigError("缺少 LLM_BASE_URL / LLM_API_KEY / LLM_MODEL 环境变量")
    app.dependency_overrides[get_llm] = raise_config
    resp = TestClient(app).post("/extract", json={"version_id": 1, "file_type": "md", "text": TEXT})
    assert resp.status_code == 503


def test_health():
    """存活探针不依赖 LLM 配置。"""
    assert TestClient(app).get("/health").json() == {"status": "UP"}
