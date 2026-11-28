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
    """LLM 配置缺失统一转 503，message 可直接被 Java 转译展示。"""
    return JSONResponse(status_code=503, content={"message": str(exc)})


@app.get("/health")
def health():
    """存活探针：不依赖 LLM 配置，供启动确认与联调。"""
    return {"status": "UP"}


@app.post("/extract", response_model=ExtractResponse)
def extract(req: ExtractRequest, llm: LlmClient = Depends(get_llm)):
    """同步提取入口：成功返回完整结果；管道整体失败转 422（Java 落 FAILED 记录）。"""
    try:
        return run_pipeline(req.version_id, req.text, req.file_type, llm)
    except ExtractionError as e:
        return JSONResponse(status_code=422, content={"message": str(e)})
