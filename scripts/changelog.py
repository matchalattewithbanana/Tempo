"""Print draft release notes for a Git revision range without publishing anything."""
import argparse
import re
import subprocess

GROUPS = {
    "feat": "Features",
    "fix": "Fixes",
    "perf": "Performance",
    "revert": "Reverts",
    "docs": "Documentation",
}


def notes(records):
    groups = {}
    for sha, subject, body in records:
        match = re.fullmatch(r"([a-z]+)(?:\([^)]+\))?(!)?: (.+)", subject)
        label = GROUPS.get(match[1], "Maintenance") if match else "Other changes"
        if (match and match[2]) or re.search(r"^BREAKING[ -]CHANGE:", body, re.M):
            label = "Breaking changes"
        summary = match[3] if match else subject
        groups.setdefault(label, []).append(f"- {summary} (`{sha[:10]}`)")
    order = ["Breaking changes", *GROUPS.values(), "Maintenance", "Other changes"]
    return "\n\n".join(
        f"## {label}\n\n" + "\n".join(groups[label]) for label in order if label in groups
    )


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def resolve(ref):
    return git("rev-parse", "--verify", "--end-of-options", ref + "^{commit}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", help="previous release tag or commit, excluded")
    parser.add_argument("head", nargs="?", default="HEAD")
    args = parser.parse_args()
    base, head = resolve(args.base), resolve(args.head)
    if subprocess.call(["git", "merge-base", "--is-ancestor", base, head]):
        parser.error("Base must be an ancestor of the candidate")
    history = git("log", "--reverse", "--no-merges", "--format=%H%x00%s%x00%b%x00", base + ".." + head)
    fields = history.split("\0")
    records = [(sha.strip(), subject, body) for sha, subject, body in
               zip(fields[::3], fields[1::3], fields[2::3])]
    print(notes(records))


if __name__ == "__main__":
    main()
