#!/usr/bin/env python3
"""Codemod: RoundedCornerShape(N.dp) -> theme-driven MaterialTheme.shapes.<role>  (or TempoShapes.pill).

Why roles instead of fixed radii: MaterialTheme.shapes is resolved from the user's Appearance corner style
(SOFT/MODERATE/SHARP). Replacing RoundedCornerShape(12.dp) with a fixed constant satisfies the ratchet but keeps
ignoring that setting.

Safety: MaterialTheme.shapes is @Composable, so it only compiles in composition. The tool tracks braces and only
rewrites sites whose nearest enclosing `fun` is @Composable and which are not inside remember/derivedStateOf/
draw/Canvas/graphicsLayer/effect lambdas. Only exact 50% pills become TempoShapes.pill, which is safe anywhere. Large fixed radii are reported for manual review.
Everything else is reported, not changed.

Usage (from repo root):
  python3 scripts/codemods/shapes_to_roles.py --report                 # dry run, per-package summary
  python3 scripts/codemods/shapes_to_roles.py --apply --only ui/home   # rewrite one package
  ./gradlew spotlessApply                                              # fixes import order/formatting
"""
import argparse
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path("app/src/main/java/me/avinas/tempo/ui")
SHAPE_RE = re.compile(r"RoundedCornerShape\(\s*(\d+(?:\.\d+)?)(\.dp)?\s*\)")
# role: (min_dp, max_dp, moderate-style radius used only to report visual delta)
ROLES = [
    ("extraSmall", 0, 5, 4),
    ("small", 6, 9, 8),
    ("medium", 10, 13, 12),
    ("large", 14, 17, 16),
    ("largeIncreased", 18, 21, 20),
    ("extraLarge", 22, 29, 28),
    ("extraLargeIncreased", 30, 36, 32),
]
NOCOMP = re.compile(
    r"(remember|rememberSaveable|derivedStateOf|drawBehind|drawWithContent|drawWithCache|onDrawBehind|"
    r"onDrawWithContent|Canvas|graphicsLayer|produceState|LaunchedEffect|DisposableEffect|SideEffect|"
    r"lazy|pointerInput|onGloballyPositioned|snapshotFlow|clickable|combinedClickable|semantics)"
    r"\s*(\([^{}]*\))?\s*(\{|$)"
)
FUN_RE = re.compile(r"\bfun\b")


def role_for(dp):
    for name, lo, hi, mod in ROLES:
        if lo <= dp <= hi:
            return name, mod
    return None, None


def scan(src):
    """Return (start, end, value, is_dp, composable_safe) for each RoundedCornerShape(...) match.

    Tracks braces with a stack. A `fun` keyword opens a pending function whose body brace is the first `{` after
    the parameter list closes (paren depth back to 0). Functions are composable when `@Composable` appears in the
    preceding few lines. Lambdas opened by non-composable constructs are marked "nocomp".
    """
    out, stack = [], []  # entries: ["fun", composable] | ["nocomp"] | ["other"]
    pending = None  # {"composable": bool, "depth": int}
    i, n = 0, len(src)
    matches = {m.start(): m for m in SHAPE_RE.finditer(src)}
    word_fun = re.compile(r"\bfun\b")
    while i < n:
        c = src[i]
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
            continue
        if src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
            continue
        if src.startswith('"""', i):
            j = src.find('"""', i + 3)
            i = n if j < 0 else j + 3
            continue
        if c == '"':
            j = i + 1
            while j < n and src[j] != '"':
                j += 2 if src[j] == "\\" else 1
            i = j + 1
            continue
        if i in matches:
            m = matches[i]
            fun_idx = max((k for k, e in enumerate(stack) if e[0] == "fun"), default=-1)
            safe = fun_idx >= 0 and stack[fun_idx][1] and not any(e[0] == "nocomp" for e in stack[fun_idx:])
            out.append((m.start(), m.end(), float(m.group(1)), bool(m.group(2)), safe))
            i = m.end()
            continue
        if c == "f" and src.startswith("fun", i) and word_fun.match(src, i) and (i == 0 or not src[i - 1].isalnum()):
            back = src[max(0, i - 160): i].split("\n")[-4:]
            pending = {"composable": any("@Composable" in x for x in back), "depth": 0, "seen_paren": False}
            i += 3
            continue
        if pending is not None:
            if c == "(":
                pending["depth"] += 1
                pending["seen_paren"] = True
            elif c == ")":
                pending["depth"] -= 1
            elif c == "=" and pending["depth"] == 0 and pending["seen_paren"] and src[i + 1] != "=":
                pending = None  # expression-bodied function: not tracked (sites inside stay unsafe)
            elif c == "{" and pending["depth"] == 0 and pending["seen_paren"]:
                stack.append(["fun", pending["composable"]])
                pending = None
                i += 1
                continue
        if c == "{":
            line_start = src.rfind("\n", 0, i) + 1
            tail = " ".join(x.strip() for x in src[max(0, line_start - 120): i].split("\n")[-3:])
            stack.append(["nocomp"] if NOCOMP.search(tail) else ["other"])
        elif c == "}" and stack:
            stack.pop()
        i += 1
    return out


def convert(path, apply):
    src = path.read_text(encoding="utf-8")
    sites = scan(src)
    stats, edits = Counter(), []
    uses_theme = uses_pill = False
    for start, end, val, is_dp, safe in sites:
        if not is_dp and val == 50:
            edits.append((start, end, "TempoShapes.pill"))
            stats["pill"] += 1
            uses_pill = True
            continue
        if not is_dp:
            stats["skip_percent"] += 1
            continue
        role, mod = role_for(val)
        if role is None:
            stats["skip_large_or_art"] += 1
            continue
        if not safe:
            stats["skip_non_composable"] += 1
            continue
        edits.append((start, end, f"MaterialTheme.shapes.{role}"))
        stats["theme"] += 1
        stats[f"delta<= {abs(val - mod):.0f}dp"] += 1
        uses_theme = True
    if edits and apply:
        for start, end, repl in sorted(edits, reverse=True):
            src = src[:start] + repl + src[end:]
        imports = []
        if uses_theme and "import androidx.compose.material3.MaterialTheme\n" not in src:
            imports.append("import androidx.compose.material3.MaterialTheme")
        if uses_pill and "import me.avinas.tempo.designsystem.TempoShapes\n" not in src:
            imports.append("import me.avinas.tempo.designsystem.TempoShapes")
        if "RoundedCornerShape(" not in src:
            src = src.replace("import androidx.compose.foundation.shape.RoundedCornerShape\n", "")
        if imports:
            last = list(re.finditer(r"^import .*$", src, re.M))
            at = last[-1].end() if last else src.find("\n", src.find("package ")) + 1
            src = src[:at] + "\n" + "\n".join(imports) + src[at:]
        path.write_text(src, encoding="utf-8")
    return stats


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true")
    ap.add_argument("--report", action="store_true")
    ap.add_argument("--only", help="package path under ui/, e.g. home or components")
    args = ap.parse_args()
    root = ROOT / args.only.replace("ui/", "") if args.only else ROOT
    pkg_stats = defaultdict(Counter)
    for path in sorted(root.rglob("*.kt")):
        if "/ui/theme/" in str(path):
            continue
        pkg = str(path.relative_to(ROOT)).split("/")[0]
        pkg_stats[pkg].update(convert(path, args.apply))
    total = Counter()
    print(f"{'package':14}{'theme':>7}{'pill':>6}{'skip:nonComposable':>20}{'skip:large/art':>16}")
    for pkg, s in sorted(pkg_stats.items(), key=lambda kv: -sum(kv[1].values())):
        total.update(s)
        if sum(s.values()):
            print(f"{pkg:14}{s['theme']:7}{s['pill']:6}{s['skip_non_composable']:20}{s['skip_large_or_art']:16}")
    print(f"\nTOTAL theme={total['theme']} pill={total['pill']} nonComposable={total['skip_non_composable']} "
          f"large/art={total['skip_large_or_art']} percent={total['skip_percent']}")
    print("visual delta vs MODERATE style:", {k: v for k, v in total.items() if k.startswith("delta")})
    print("mode:", "APPLIED" if args.apply else "dry run (nothing written)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
