"""FastAPI 入口。仅本机访问、无鉴权（单用户练手阶段，见架构文档）。

启动：uvicorn app.main:app --host 127.0.0.1 --port 8000
"""

import logging
import os

from fastapi import Depends, FastAPI
from fastapi.responses import JSONResponse

from .case_generator import CaseGenerationError, run_generate_cases
from .extractor import LlmClient, LlmConfigError
from .pipeline import ExtractionError, run_pipeline
from .review_agent import ReviewError, run_review_cases
from .schema import (
    ExtractRequest,
    ExtractResponse,
    GenerateCasesRequest,
    GenerateCasesResponse,
    ReviewCasesRequest,
    ReviewCasesResponse,
)

logging.basicConfig(level=logging.INFO)

app = FastAPI(title="asset-ai", description="1.2 需求结构化提取 / 1.3 用例生成 / 1.4 评审 Agent 服务")


def _load_dotenv_if_present(path):
    """补缺式 .env 加载：只填补未设置的环境变量，已有变量优先。"""
    if not os.path.exists(path):
        return
    with open(path, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, _, value = line.partition("=")
            key = key.strip()
            value = value.strip().strip('"').strip("'")
            if key and key not in os.environ:
                os.environ[key] = value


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


@app.post("/generate-cases", response_model=GenerateCasesResponse)
def generate_cases(req: GenerateCasesRequest, llm: LlmClient = Depends(get_llm)):
    """同步生成测试用例草稿；整体失败转 422（Java 落 FAILED 记录）。"""
    try:
        return run_generate_cases(req, llm)
    except CaseGenerationError as e:
        return JSONResponse(status_code=422, content={"message": str(e)})


@app.post("/review-cases", response_model=ReviewCasesResponse)
def review_cases(req: ReviewCasesRequest, llm: LlmClient = Depends(get_llm)):
    """同步评审测试用例草稿（Agent 循环）；整体失败转 422（Java 落 FAILED 记录）。"""
    try:
        return run_review_cases(req, llm)
    except ReviewError as e:
        return JSONResponse(status_code=422, content={"message": str(e)})
