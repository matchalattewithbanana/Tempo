#!/usr/bin/env python3
"""Estimate UI adoption debt with narrow exclusions for fixed art, pills and tweens.

  python3 scripts/debt_report.py            # table to stdout
  python3 scripts/debt_report.py --markdown > docs/design/adoption-metrics.md
"""
import argparse
import collections
import re
from pathlib import Path

UI = Path("app/src/main/java/me/avinas/tempo/ui")
ART_PATHS = {
    Path("youtube/TakeoutTutorialOptions.kt"),
    Path("onboarding/OnboardingMockups.kt"),
    Path("components/ShareTheme.kt"),
    Path("home/components/InsightFeatureVisualizers.kt"),
}
# Preserve palette exclusions without hiding all new code under Spotlight.
PALETTE_PATHS = {
    Path("appearance/AppearancePalette.kt"),
    Path("theme/Color.kt"),
    Path("profile/ProfileBadges.kt"),
    Path("spotlight/SpotlightCards.kt"),
    Path("spotlight/SpotlightDiscoveryCards.kt"),
    Path("spotlight/SpotlightLoyaltyCards.kt"),
    Path("spotlight/SpotlightMomentumCards.kt"),
    Path("spotlight/SpotlightStoryAchievementPages.kt"),
    Path("spotlight/SpotlightStoryConclusionPage.kt"),
    Path("spotlight/SpotlightStoryDiscoveryPages.kt"),
    Path("spotlight/SpotlightStoryIdentityPages.kt"),
    Path("spotlight/SpotlightStoryScreen.kt"),
    Path("spotlight/SpotlightStorySessionPages.kt"),
    Path("spotlight/SpotlightStoryTopPages.kt"),
    Path("spotlight/canvas/BackgroundPickerSheet.kt"),
    Path("spotlight/canvas/CanvasCardItem.kt"),
    Path("spotlight/canvas/ShareCanvasScreen.kt"),
}
PATTERNS = {
    "color": r"Color\s*\(\s*0x",
    "shape_lit": r"\bRoundedCornerShape\s*\(\s*(?:percent\s*=\s*)?[0-9.]+(?:\.dp)?\s*,?\s*\)",
    "tween": r"\btween\s*\(",
    "tiny_font": r"fontSize = (?:[0-9]|10)(?:\.[0-9]+)?\.sp",
    "font": r"fontSize = [0-9]",
    "text_lit": r"Text\(\s*(?:text\s*=\s*)?\"[A-Za-z]",
    "cd_null": r"contentDescription = null",
    "collect": r"collectAsState\(\)",
}


# Keep the historical text_lit counter intact. Audit direct Text arguments separately,
# including templates beginning with a dollar sign and strings starting with punctuation.
TEXT_ARGUMENT = re.compile(r'\bText\s*\(\s*(?:text\s*=\s*)?"((?:\\.|[^"\\\n])*)"')


def text_sites(source):
    for match in TEXT_ARGUMENT.finditer(source):
        literal = match[1]
        if not literal.strip():
            continue
        if re.match(r"\s*\+", source[match.end():]):
            kind = "concatenation"
        elif re.search(r"(?<!\\)\$", literal):
            kind = "template"
        else:
            kind = "literal"
        yield source.count("\n", 0, match.start()) + 1, kind


PILL = re.compile(r"\bRoundedCornerShape\s*\(\s*(?:percent\s*=\s*)?50\s*,?\s*\)")
ANIMATION_CALL = re.compile(r"(?:\.\s*(animateTo)\b|\b(infiniteRepeatable)\b)\s*\(")
TWEEN_ARG = re.compile(r"\s*(?:(animationSpec|animation)\s*=\s*)?(tween)\s*\(")
ARG_TOKEN = re.compile(
    r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
    r'|//[^\n]*|/\*[\s\S]*?\*/|[()\[\]{},]'
)
CLOSER = {"(": ")", "[": "]", "{": "}"}


def argument_spans(source, start, end):
    """Split at top-level commas; nested calls, lambdas and literals can contain commas."""
    spans = []
    stack = []
    for match in ARG_TOKEN.finditer(source, start, end):
        token = match[0]
        if token in CLOSER:
            stack.append(CLOSER[token])
        elif token in CLOSER.values():
            if not stack and token == ")":
                return spans + [(start, match.start())]
            if not stack or stack.pop() != token:
                break
        elif token == "," and not stack:
            spans.append((start, match.start()))
            start = match.end()
    return []


def excluded_tweens(source):
    exclusions = {}
    for call in ANIMATION_CALL.finditer(source):
        for index, (start, end) in enumerate(argument_spans(source, call.end(), len(source))):
            tween = TWEEN_ARG.match(source, start, end)
            if not tween:
                continue
            name = tween[1]
            if call[1] == "animateTo" and (name == "animationSpec" or (name is None and index == 1)):
                category = "animate_to"
            elif call[2] == "infiniteRepeatable" and index == 0 and name in (None, "animation"):
                category = "infinite_repeat"
            else:
                continue
            # Only exclude a whole tween argument, not a tween with a chained call or operator.
            args = argument_spans(source, tween.end(), end)
            if args and not source[args[-1][1] + 1:end].strip():
                exclusions[tween.start(2)] = category
    return exclusions


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--markdown", action="store_true")
    ap.add_argument("--text-sites", type=Path, help="Write direct Text argument locations as TSV")
    args = ap.parse_args()
    sites = []
    per = collections.defaultdict(collections.Counter)
    excluded = collections.Counter()
    for p in UI.rglob("*.kt"):
        s = p.read_text(encoding="utf-8")
        path = p.relative_to(UI)
        counts = per[path.parts[0]]
        if args.text_sites:
            scope = "art" if path in ART_PATHS else "ui"
            for line, kind in text_sites(s):
                sites.append((path.as_posix(), line, scope, kind))
        for key, pattern in PATTERNS.items():
            n = len(re.findall(pattern, s))
            if key == "text_lit" and path in ART_PATHS:
                excluded["art_text"] += n
            if key == "color" and path in ART_PATHS | PALETTE_PATHS:
                excluded["art_color"] += n
            elif key == "shape_lit" and path in ART_PATHS:
                excluded["art_shape_lit"] += n
            else:
                counts[key] += n
        if path not in ART_PATHS:
            n = len(PILL.findall(s))
            excluded["pill"] += n
            counts["shape_lit"] -= n
        tweens = excluded_tweens(s)
        excluded.update(tweens.values())
        counts["tween"] -= len(tweens)
    if args.text_sites:
        with args.text_sites.open("w", encoding="utf-8") as report:
            print("path", "line", "scope", "kind", sep="\t", file=report)
            for row in sorted(sites):
                print(*row, sep="\t", file=report)
    cols = ["color", "shape_lit", "tween", "tiny_font", "font", "text_lit", "cd_null", "collect"]
    tot = collections.Counter()
    rows = []
    for pkg, c in per.items():
        tot.update(c)
        rows.append((sum(c[k] for k in ("color", "shape_lit", "tween", "font", "text_lit")), pkg, c))
    rows.sort(reverse=True)
    head = f"{'package':14}" + "".join(f"{k:>10}" for k in cols)
    exclusion_summary = (
        f"Of {tot['text_lit']} text_lit matches, {excluded['art_text']} are in exact art paths "
        f"and {tot['text_lit'] - excluded['art_text']} are outside.",
        f"Excluded color literals in exact art and palette paths: {excluded['art_color']}",
        f"Excluded shape literals in exact art paths: {excluded['art_shape_lit']}",
        f"Excluded 50% rounded corners outside art paths: {excluded['pill']}",
        f"Excluded direct animateTo tweens: {excluded['animate_to']}",
        f"Excluded direct infinite-repeat tweens: {excluded['infinite_repeat']}",
    )
    if args.markdown:
        print("# UI adoption metrics (generated by scripts/debt_report.py; do not edit by hand)\n")
        print("Counters are regex estimates, not Kotlin syntax analysis; comments and strings may be counted, "
              "and alternative syntax may be missed.\n")
        for line in exclusion_summary:
            print(f"- {line}")
        print("\nExact art paths (relative to the UI root; color and shape only): "
              + ", ".join(f"`{path.as_posix()}`" for path in sorted(ART_PATHS)) + ".\n")
        print("Exact palette paths (color only; replaces the previous blanket Spotlight exclusion): "
              + ", ".join(f"`{path.as_posix()}`" for path in sorted(PALETTE_PATHS)) + ".\n")
        print("| package | " + " | ".join(cols) + " |\n|---|" + "---|" * len(cols))
        for _, pkg, c in rows:
            print(f"| {pkg} | " + " | ".join(str(c[k]) for k in cols) + " |")
        print("| **total** | " + " | ".join(f"**{tot[k]}**" for k in cols) + " |")
    else:
        print("\n".join(exclusion_summary))
        print(head)
        for _, pkg, c in rows:
            print(f"{pkg:14}" + "".join(f"{c[k]:10}" for k in cols))
        print(f"{'TOTAL':14}" + "".join(f"{tot[k]:10}" for k in cols))


if __name__ == "__main__":
    main()
