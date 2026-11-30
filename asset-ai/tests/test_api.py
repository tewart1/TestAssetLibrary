"""接口层测试：TestClient + 依赖覆盖，不触网。"""

import json
import os

from fastapi.testclient import TestClient

from app.extractor import PROMPT_VERSION, LlmConfigError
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
    assert body["prompt_version"] == PROMPT_VERSION  # v2：表格逐行引用规则随版本号可追溯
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


def test_llm_base_url_should_not_include_chat_completions(monkeypatch):
    """OpenAI SDK 会自行拼接 /chat/completions，配置完整路径会触发难懂的 301/400。"""
    monkeypatch.setenv("LLM_BASE_URL", "http://relay.example/api/relay/v1/chat/completions")
    monkeypatch.setenv("LLM_API_KEY", "key")
    monkeypatch.setenv("LLM_MODEL", "model")

    from app.extractor import LlmClient

    try:
        LlmClient.from_env()
    except LlmConfigError as e:
        assert "/chat/completions" in str(e)
    else:
        raise AssertionError("完整 chat/completions 路径应被配置自检拒绝")


def test_health():
    """存活探针不依赖 LLM 配置。"""
    assert TestClient(app).get("/health").json() == {"status": "UP"}


def test_load_dotenv_fills_missing_vars_without_overwriting_existing(monkeypatch, tmp_path):
    """根 .env 只补缺；已有环境变量保持优先，避免 shell 注入被本地文件覆盖。"""
    from app import main

    env = tmp_path / ".env"
    env.write_text(
        "LLM_BASE_URL=http://fallback.example/v1\n"
        "LLM_API_KEY=fallback-key\n"
        "LLM_MODEL=fallback-model\n",
        encoding="utf-8",
    )

    monkeypatch.setenv("LLM_BASE_URL", "http://already-set.example/v1")
    monkeypatch.delenv("LLM_API_KEY", raising=False)
    monkeypatch.delenv("LLM_MODEL", raising=False)

    main._load_dotenv_if_present(env)

    assert os.environ["LLM_BASE_URL"] == "http://already-set.example/v1"
    assert os.environ["LLM_API_KEY"] == "fallback-key"
    assert os.environ["LLM_MODEL"] == "fallback-model"
