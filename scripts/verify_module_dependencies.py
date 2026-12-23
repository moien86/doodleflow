#!/usr/bin/env python3
"""Checks every module's project() dependencies against docs/ARCHITECTURE.md and detects cycles.

Also cross-checks that settings.gradle.kts, the on-disk module directories and the namespaces agree,
and that no module declares a library absent from gradle/libs.versions.toml.
"""
import re, sys, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent

CORE = {":core:domain", ":core:model", ":core:common"}
ALLOWED = {
    ":app": "*",
    ":core:common": set(),
    ":core:model": set(),
    ":core:domain": {":core:model", ":core:common"},
    ":core:database": {":core:model", ":core:common"},
    ":core:data": {":core:domain", ":core:database", ":core:model", ":core:common"},
    ":core:designsystem": {":core:model"},
    ":engine:image": {":core:domain", ":core:model", ":core:common"},
    ":engine:drawing": {":core:domain", ":core:model", ":core:common"},
    ":engine:billing": {":core:domain", ":core:model", ":core:common"},
}
# Features depend on abstractions only. They must never depend on :core:data or an :engine:*.
for f in ("home", "library", "editor", "creations", "settings", "overlay"):
    ALLOWED[f":feature:{f}"] = CORE | {":core:designsystem"}

VERSION_KEYS = {m.lower() for m in re.findall(r'^(\w+)\s*=', (ROOT / "gradle" / "libs.versions.toml").read_text(encoding="utf-8"), re.M)}


def build_file(mod):
    return ROOT / mod.strip(":").replace(":", "/") / "build.gradle.kts"


graph, errors = {}, []
for mod in ALLOWED:
    path = build_file(mod)
    if not path.exists():
        errors.append(f"{mod}: missing build.gradle.kts")
        continue
    text = path.read_text(encoding="utf-8")
    if re.search(r'^(?:<{7}(?: .*)?|={7}|>{7}(?: .*)?)$', text, re.M):
        errors.append(f"{mod}: unresolved merge markers in build.gradle.kts")
    deps = set(re.findall(r'project\("(:[^"]+)"\)', text))
    graph[mod] = deps
    allowed = ALLOWED[mod]
    if allowed != "*":
        for d in sorted(deps - allowed):
            errors.append(f"{mod} -> {d} is not allowed by the dependency rules")
    ns = re.search(r'namespace = "([^"]+)"', text)
    expected = "com.doodleflow" if mod == ":app" else "com.doodleflow." + mod.strip(":").replace(":", ".")
    if not ns:
        errors.append(f"{mod}: no namespace declared")
    elif ns.group(1) != expected:
        errors.append(f"{mod}: namespace {ns.group(1)!r} != {expected!r}")

# Every included module must be listed in ALLOWED, and vice versa.
settings = (ROOT / "settings.gradle.kts").read_text(encoding="utf-8")
included = set(re.findall(r'include\("(:[^"]+)"\)', settings))
if included != set(ALLOWED):
    errors.append(f"settings.gradle.kts include mismatch: {included ^ set(ALLOWED)}")
for mod in sorted(included):
    if not (ROOT / mod.strip(":").replace(":", "/")).is_dir():
        errors.append(f"{mod} is included but has no directory")

# Version catalog usage: libs.foo.bar -> foo-bar entry must exist.
catalog = (ROOT / "gradle" / "libs.versions.toml").read_text(encoding="utf-8")
catalog_libs = set(re.findall(r'^([a-z0-9]+(?:-[a-z0-9]+)*)\s*=\s*\{[^}]*module', catalog, re.M))
catalog_plugins = set(re.findall(r'^([a-z0-9]+(?:-[a-z0-9]+)*)\s*=\s*\{[^}]*id', catalog, re.M))
for mod, path in ((m, build_file(m)) for m in ALLOWED):
    if not path.exists():
        continue
    for ref in re.findall(r'libs\.((?:[A-Za-z0-9]+\.)+[A-Za-z0-9]+)', path.read_text(encoding="utf-8")):
        parts = ref.split(".")
        if parts[0] == "versions":  # libs.versions.compileSdk.get() -> compileSdk
            if parts[1].lower() not in VERSION_KEYS:
                errors.append(f"{mod}: libs.{ref} names no [versions] entry")
            continue
        if parts[0] == "plugins":  # libs.plugins.android.application -> android-application
            if "-".join(p.lower() for p in parts[1:]) not in catalog_plugins:
                errors.append(f"{mod}: libs.{ref} names no [plugins] entry")
            continue
        key = "-".join(p.lower() for p in parts)
        if key not in catalog_libs:
            errors.append(f"{mod}: libs.{ref} resolves to no [libraries] entry")

# Cycle detection over the whole declared graph.
state = {}


def visit(n, stack):
    if state.get(n) == 1:
        errors.append("cycle: " + " -> ".join(stack + [n]))
        return
    if state.get(n) == 2:
        return
    state[n] = 1
    for d in sorted(graph.get(n, ())):
        visit(d, stack + [n])
    state[n] = 2


for m in graph:
    visit(m, [])

print(f"modules checked: {len(graph)}")
if errors:
    print("FAILED")
    for e in errors:
        print(" -", e)
    sys.exit(1)
print("OK: includes, module directories, dependency directions, namespaces, catalog refs and acyclicity verified")
