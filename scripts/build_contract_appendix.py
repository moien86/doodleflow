#!/usr/bin/env python3
"""Regenerates docs/ARCHITECTURE_CONTRACT.md: hand-written head (docs/.contract_head.md) + embedded sources."""
import pathlib
ROOT = pathlib.Path(__file__).resolve().parent.parent
base = "src/main/kotlin/com/doodleflow/"
groups = [
    ("Models: `com.doodleflow.core.model`", ROOT / "core/model" / base / "core/model"),
    ("Repository interfaces: `com.doodleflow.core.domain.repository`", ROOT / "core/domain" / base / "core/domain/repository"),
    ("Engine interfaces: `com.doodleflow.core.domain.engine`", ROOT / "core/domain" / base / "core/domain/engine"),
    ("Gesture dispatch: `com.doodleflow.core.domain.access`", ROOT / "core/domain" / base / "core/domain/access"),
    ("Execution profiles: `com.doodleflow.core.domain.execution`", ROOT / "core/domain" / base / "core/domain/execution"),
    ("Pricing: `com.doodleflow.core.domain.pricing`", ROOT / "core/domain" / base / "core/domain/pricing"),
    ("Shared infrastructure: `com.doodleflow.core.common`", ROOT / "core/common" / base / "core/common"),
]
out = [(ROOT / "docs/.contract_head.md").read_text()]
for title, d in groups:
    out.append(f"\n### {title}\n")
    for f in sorted(d.rglob("*.kt")):
        rel = f.relative_to(d).as_posix()
        name = rel if "/" in rel else f.name
        body = "\n".join(l for l in f.read_text(encoding="utf-8").splitlines() if not l.startswith("package "))
        out.append(f"`{name}`\n```kotlin\n{body.strip()}\n```\n")
(ROOT / "docs/ARCHITECTURE_CONTRACT.md").write_text("\n".join(out))
print("regenerated docs/ARCHITECTURE_CONTRACT.md")
