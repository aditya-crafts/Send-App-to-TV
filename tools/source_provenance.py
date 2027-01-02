"""Read-only source similarity screening against an owner-supplied archive."""
import argparse
from collections import Counter, defaultdict
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET


def git_bytes(repo, *args):
    return subprocess.check_output(["git", "-C", str(repo), *args])


def snapshot(repo, ref):
    paths = git_bytes(repo, "ls-tree", "-r", "-z", "--name-only", ref,
                      "--", "app/src").decode().split("\0")
    return {p: git_bytes(repo, "show", f"{ref}:{p}") for p in paths if p}


def candidate_files(root):
    src = root / "app" / "src"
    if not src.is_dir():
        raise ValueError(f"Missing application source directory: {src}")
    return {p.relative_to(root).as_posix(): p.read_bytes()
            for p in src.rglob("*") if p.is_file()}


def exact_pairs(left, right):
    index = defaultdict(list)
    for name, data in right.items():
        index[data].append(name)
    return [(p, q) for p, data in left.items() for q in index.get(data, ())]


def tokens(data):
    source = data.decode("utf-8", errors="replace")
    source = re.sub(r"(?m)^\s*(?:package|import)\s+[^;]*;", "", source)
    return re.findall(r"\w+|[^\w\s]", source)


def overlap(left, right, suffix, window=40):
    index = defaultdict(set)
    for name, data in right.items():
        if name.endswith(suffix):
            seq = tokens(data)
            for pos in range(len(seq) - window + 1):
                index[tuple(seq[pos:pos + window])].add(name)
    matches = []
    for name, data in left.items():
        if name.endswith(suffix):
            seq = tokens(data)
            counts = Counter()
            for pos in range(len(seq) - window + 1):
                counts.update(index.get(tuple(seq[pos:pos + window]), ()))
            matches.extend((n, name, other) for other, n in counts.items() if n >= 5)
    return sorted(matches, reverse=True)


def vector_paths(data):
    key = "{http://schemas.android.com/apk/res/android}pathData"
    try:
        for element in ET.fromstring(data).iter():
            value = re.sub(r"\s+", "", element.attrib.get(key, ""))
            if len(value) > 20:
                yield value
    except ET.ParseError:
        return


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-repo", type=Path, required=True)
    parser.add_argument("--baseline", default="2b36beb")
    parser.add_argument("--historical", default="v2.1.1")
    parser.add_argument("--candidate", type=Path, default=Path("."))
    args = parser.parse_args()
    baseline = snapshot(args.baseline_repo, args.baseline)
    historical = snapshot(args.baseline_repo, args.historical)
    current = candidate_files(args.candidate)
    print(f"Baseline: {len(baseline)}; historical: {len(historical)}; candidate: {len(current)}")
    exact = exact_pairs(current, baseline)
    retained = exact_pairs(current, historical)
    print("Byte-identical baseline pairs:", len(exact))
    for left, right in exact:
        print(left, "<-", right)
    print("Byte-identical historical pairs:", len(retained))
    print("Historical pairs whose old path also existed in baseline:",
          sum(right in baseline for _, right in retained))
    for suffix in (".java", ".xml"):
        matches = overlap(current, baseline, suffix)
        print(f"{suffix} overlap candidates (40 tokens, >=5 matching windows):", len(matches))
        for count, left, right in matches:
            print(count, left, "<-", right)
    paths = defaultdict(set)
    for name, data in baseline.items():
        if name.endswith(".xml"):
            for value in vector_paths(data):
                paths[value].add(name)
    matches = set()
    for name, data in current.items():
        if name.endswith(".xml"):
            for value in vector_paths(data):
                matches.update((name, other) for other in paths.get(value, ()))
    print("Matching vector path pairs:", len(matches))
    for left, right in sorted(matches):
        print(left, "<-", right)
    print("Screening only: similarity is not a license or authorship determination.")


if __name__ == "__main__":
    main()
