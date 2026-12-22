"""The language model behind the glasses' assistant, reached through OpenRouter."""
import os

from dotenv import load_dotenv
from langchain_openai import ChatOpenAI

load_dotenv()

OPENROUTER_URL = "https://openrouter.ai/api/v1"
# OpenAI model through OpenRouter; it must support tools and images. Set AI_MODEL in .env to change it
# (e.g. openai/gpt-6.2-astra for the larger model).
DEFAULT_MODEL = "openai/gpt-6.2-sol"


class AIUnavailable(RuntimeError):
    """The assistant can't be used: no API key, or OpenRouter refused it."""


def get_api_key() -> str:
    api_key = os.getenv("OPEN_ROUTER_KEY") or os.getenv("OPENROUTER_API_KEY")
    if not api_key:
        raise AIUnavailable("OPEN_ROUTER_KEY is not set in AI/.env")
    return api_key


def get_llm(
    model: str | None = None,
    temperature: float = 0.3,
    max_tokens: int | None = 600,
    max_retries: int = 2,
    timeout: float = 45,
) -> ChatOpenAI:
    return ChatOpenAI(
        api_key=get_api_key(),
        base_url=OPENROUTER_URL,
        model=model or os.getenv("AI_MODEL") or DEFAULT_MODEL,
        temperature=temperature,
        max_tokens=max_tokens,
        max_retries=max_retries,
        timeout=timeout,
        default_headers={
            "HTTP-Referer": os.getenv("OPENROUTER_SITE_URL", "http://localhost"),
            "X-Title": os.getenv("OPENROUTER_APP_NAME", "Gabai"),
        },
    )
