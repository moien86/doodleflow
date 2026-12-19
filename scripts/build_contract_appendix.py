#!/usr/bin/env python3
"""Regenerates docs/ARCHITECTURE_CONTRACT.md: hand-written head (docs/.contract_head.md) + embedded sources."""
import pathlib
ROOT = pathlib.Path(__file__).resolve().parent.parent
base = "src/main/kotlin/com/doodleflow/"
groups = [
    ("Models: `com.doodleflow.core.model`", ROOT / "core/model" / base / "core/model"),
    ("Repository interfaces: `com.doodleflow.core.domain.repository`", ROOT / "core/domain" / base / "core/domain/repository"),
    ("Engine interfaces: `com.doodleflow.core.domain.engine`", ROOT / "core/domain" / base / "core/domain/engine"),
    ("Pricing: `com.doodleflow.core.domain.pricing`", ROOT / "core/domain" / base / "core/domain/pricing"),
    ("Errors: `com.doodleflow.core.common`", ROOT / "core/common" / base / "core/common"),
]
out = [(ROOT / "docs/.contract_head.md").read_text()]
for title, d in groups:
    out.append(f"\n### {title}\n")
    for f in sorted(d.glob("*.kt")):
        body = "\n".join(l for l in f.read_text().splitlines() if not l.startswith("package "))
        out.append(f"`{f.name}`\n```kotlin\n{body.strip()}\n```\n")
(ROOT / "docs/ARCHITECTURE_CONTRACT.md").write_text("\n".join(out))
print("regenerated docs/ARCHITECTURE_CONTRACT.md")
