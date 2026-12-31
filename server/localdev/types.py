"""Writes web/src/types.ts from the server's own answers, so the pages can't expect something it doesn't send.

Run it after changing an answer: python -m localdev.types
"""

from pathlib import Path
from typing import Any

from pydantic.json_schema import models_json_schema

from portal import app
from portal.answers import Answer

FILE = Path(__file__).parent.parent.parent / "web" / "src" / "types.ts"
assert app  # Loads every answer.


def _every(kind: type[Answer]) -> list[type[Answer]]:
    return [found for child in kind.__subclasses__() for found in (child, *_every(child))]


def _type(schema: dict[str, Any]) -> str:
    if "$ref" in schema:
        return str(schema["$ref"]).split("/")[-1]
    if "anyOf" in schema:
        return " | ".join(_type(option) for option in schema["anyOf"])
    if "enum" in schema:
        return " | ".join(f'"{value}"' for value in schema["enum"])
    if schema["type"] == "array":
        return f"{_type(schema['items'])}[]"
    if schema["type"] == "object":
        return f"Partial<Record<{_type(schema['propertyNames'])}, {_type(schema['additionalProperties'])}>>"
    return {"integer": "number", "null": "null", "boolean": "boolean", "string": "string"}[schema["type"]]


def write() -> str:
    models = sorted(_every(Answer), key=lambda model: model.__name__)
    _, schema = models_json_schema([(model, "serialization") for model in models], by_alias=True)
    parts = ["// Written by server/localdev/types.py. Change the answers there, not this file.\n"]
    for name, definition in sorted(schema["$defs"].items()):
        if "enum" in definition:
            parts.append(f"export type {name} = {_type(definition)};\n")
            continue
        fields = "".join(f"  {field}: {_type(kind)};\n" for field, kind in definition["properties"].items())
        parts.append(f"export interface {name} {{\n{fields}}}\n")
    return "\n".join(parts)


if __name__ == "__main__":
    FILE.write_text(write(), encoding="utf-8", newline="\n")
