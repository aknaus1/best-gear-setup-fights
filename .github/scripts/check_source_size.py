"""Estimate the comment-free size of src/main/java against the Plugin Hub's review cap.

The Plugin Hub reviews plugins under about 200k tokens of comment-stripped source. The exact tokenizer isn't
available here, so this counts characters and estimates 3.5 per token, which is on the cautious side for Java.
It fails above the cap and warns above 90% of it, and prints the files listed in the engine manifest and this
plugin's own code separately.

  python .github/scripts/check_source_size.py
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
SOURCE = ROOT / "src/main/java"
CHARS_PER_TOKEN = 3.5
CAP_TOKENS = 200_000
# String and char literals are kept whole, so a "//" inside one isn't taken for a comment.
PARTS = re.compile(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|/\*.*?\*/|//[^\n]*', re.S)


def stripped(text):
    text = PARTS.sub(lambda m: m.group(0) if m.group(0)[0] in "\"'" else "", text)
    return "\n".join(line.rstrip() for line in text.splitlines() if line.strip())


def main():
    manifest = (ROOT / "tools/engine-manifest.txt").read_text(encoding="utf-8")
    copied = {line.split("  ", 1)[1] for line in manifest.splitlines() if line and not line.startswith("#")}
    mirror = own = 0
    for path in sorted(SOURCE.rglob("*.java")):
        size = len(stripped(path.read_text(encoding="utf-8")))
        mirrored = path.relative_to(ROOT).as_posix() in copied
        mirror += size if mirrored else 0
        own += 0 if mirrored else size
    tokens = (mirror + own) / CHARS_PER_TOKEN
    print(f"engine mirror {mirror:,} chars, own code {own:,} chars: about {tokens:,.0f} of {CAP_TOKENS:,} tokens")
    if tokens > CAP_TOKENS:
        print(f"::error::src/main/java is about {tokens:,.0f} tokens, over the Plugin Hub's {CAP_TOKENS:,}")
        sys.exit(1)
    if tokens > 0.9 * CAP_TOKENS:
        print(f"::warning::src/main/java is about {tokens:,.0f} tokens, within 10% of the Plugin Hub's {CAP_TOKENS:,}")


if __name__ == "__main__":
    main()
