"""FastAPI 入口。仅本机访问、无鉴权（单用户练手阶段，见架构文档）。

启动：uvicorn app.main:app --host 127.0.0.1 --port 8000
"""

import logging

from fastapi import Depends, FastAPI
from fastapi.responses import JSONResponse

from .extractor import LlmClient, LlmConfigError
from .pipeline import ExtractionError, run_pipeline
from .schema import ExtractRequest, ExtractResponse

logging.basicConfig(level=logging.INFO)

app = FastAPI(title="asset-ai", description="1.2 需求结构化提取服务")


def get_llm() -> LlmClient:
    """依赖注入点：测试用 dependency_overrides 替换为 mock。"""
    return LlmClient.from_env()


@app.exception_handler(LlmConfigError)
async def llm_config_error_handler(request, exc):
    return JSONResponse(status_code=503, content={"message": str(exc)})


@app.get("/health")
def health():
    return {"status": "UP"}


@app.post("/extract", response_model=ExtractResponse)
def extract(req: ExtractRequest, llm: LlmClient = Depends(get_llm)):
    try:
        return run_pipeline(req.version_id, req.text, req.file_type, llm)
    except ExtractionError as e:
        return JSONResponse(status_code=422, content={"message": str(e)})
