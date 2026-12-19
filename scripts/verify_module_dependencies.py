#!/usr/bin/env python3
"""Checks every module's project() dependencies against the architecture contract and detects cycles."""
import re, sys, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
ALLOWED = {
    ":app": "*",
    ":core:common": set(),
    ":core:model": set(),
    ":core:domain": {":core:model", ":core:common"},
    ":core:database": {":core:model", ":core:common"},
    ":core:data": {":core:domain", ":core:database", ":core:model"},
    ":core:designsystem": set(),
    ":engine:image": {":core:domain", ":core:model", ":core:common"},
    ":engine:drawing": {":core:domain", ":core:model", ":core:common"},
}
for f in ("home", "library", "editor", "settings"):
    ALLOWED[f":feature:{f}"] = {":core:domain", ":core:model", ":core:designsystem"}
ALLOWED[":feature:overlay"] = {":core:domain", ":core:model", ":core:designsystem", ":engine:drawing"}

graph, errors = {}, []
for mod in ALLOWED:
    path = ROOT / mod.strip(":").replace(":", "/") / "build.gradle.kts"
    if not path.exists():
        errors.append(f"{mod}: missing build.gradle.kts"); continue
    deps = set(re.findall(r'project\("(:[^"]+)"\)', path.read_text()))
    graph[mod] = deps
    allowed = ALLOWED[mod]
    if allowed != "*":
        for d in sorted(deps - allowed):
            errors.append(f"{mod} -> {d} is not allowed")
    ns = re.search(r'namespace = "([^"]+)"', path.read_text())
    expected = "com.doodleflow" if mod == ":app" else "com.doodleflow." + mod.strip(":").replace(":", ".")
    if not ns or ns.group(1) != expected:
        errors.append(f"{mod}: namespace {ns.group(1) if ns else None!r} != {expected!r}")

state = {}
def visit(n, stack):
    if state.get(n) == 1:
        errors.append("cycle: " + " -> ".join(stack + [n])); return
    if state.get(n) == 2: return
    state[n] = 1
    for d in graph.get(n, ()): visit(d, stack + [n])
    state[n] = 2
for m in graph: visit(m, [])

settings = (ROOT / "settings.gradle.kts").read_text()
included = set(re.findall(r'include\("(:[^"]+)"\)', settings))
if included != set(ALLOWED): errors.append(f"settings.gradle.kts include mismatch: {included ^ set(ALLOWED)}")

print(f"modules checked: {len(graph)}")
if errors:
    print("FAILED"); [print(" -", e) for e in errors]; sys.exit(1)
print("OK: dependency directions, namespaces, includes and acyclicity verified")
