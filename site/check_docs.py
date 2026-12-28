#!/usr/bin/env python3
"""
Checks that the wiki still matches the code. Run it after changing either one:

    python3 site/check_docs.py

It needs nothing installed. The Build job runs it on every push. What it looks for:

  1. links to pages and headings that don't exist
  2. pages missing from the sidebar (site/build.py) or from the overview (docs/Home.md)
  3. source files that are missing from the code map (docs/Architecture.md)
  4. files, classes and functions named in the docs that aren't in the code any more
  5. rows on the Settings screen that docs/Settings.md doesn't mention
  6. menu paths like "Settings › Live view › Pan/tilt speed" that don't exist
  7. test classes missing from docs/Building-and-testing.md

It can't tell whether a sentence is true. That part is still up to you.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"
SRC = ROOT / "app/src/main/java/io/github/lionblaze55/vigil"
PAGES = {p.name: p.read_text() for p in sorted(DOCS.glob("*.md"))}
DEV_PAGES = ["Developer-guide.md", "Architecture.md", "How-it-works.md", "Making-changes.md", "Talking-to-cameras.md",
             "Finding-problems.md", "Building-and-testing.md", "Releasing.md", "Upkeep.md", "Your-own-version.md"]

# Names the docs use on purpose although they aren't in the code: examples, files on the phone, and
# words from other tools.
NOT_IN_CODE = {
    "fadeAfterSec", "HelpScreen", "org.example.mycam",
    "shared_prefs/settings.xml", "shared_prefs/cameras.xml", "shared_prefs/secrets.xml", "shared_prefs/view.xml",
    "Lighting", "MotionDetect", "VideoColor", "AudioOutputVolume",
    "INSTALL_FAILED_UPDATE_INCOMPATIBLE", "curl",
}

problems = []


def problem(where, what):
    problems.append(f"{where}: {what}")


def without_code(text):
    """The text with ``` blocks taken out. What's in them are examples and commands."""
    return re.sub(r"^\s*```.*?^\s*```", "", text, flags=re.S | re.M)


def anchors(text):
    """The #anchors of a page's headings, made the way the website makes them."""
    out = set()
    for heading in re.findall(r"^#+\s+(.+)$", without_code(text), re.M):
        plain = re.sub(r"[`*]|\[([^\]]*)\]\([^)]*\)", r"\1", heading)
        out.add(re.sub(r"[-\s]+", "-", re.sub(r"[^\w\s-]", "", plain).strip().lower()))
    return out


def check_links():
    files = {f"docs/{name}": text for name, text in PAGES.items()}
    for name in ["README.md", "CONTRIBUTING.md"]:
        files[name] = (ROOT / name).read_text()
    for name, text in files.items():
        base = (ROOT / name).parent
        for target in re.findall(r"\]\(([^)\s]+)\)", without_code(text)):
            if re.match(r"[a-z]+:", target):
                continue
            path, _, anchor = target.partition("#")
            file = (base / path).resolve() if path else ROOT / name
            if not file.exists():
                problem(name, f"link to {target}, which doesn't exist")
            elif anchor and file.suffix == ".md" and anchor not in anchors(file.read_text()):
                problem(name, f"link to {target}, but that page has no such heading")


def check_pages_listed():
    sidebar = (ROOT / "site/build.py").read_text()
    for name in PAGES:
        if f'("{name[:-3]}",' not in sidebar:
            problem(f"docs/{name}", "not in WIKI_PARTS in site/build.py, so it has no place in the sidebar")
        if name != "Home.md" and f"({name})" not in PAGES["Home.md"]:
            problem(f"docs/{name}", "not listed in docs/Home.md")
    for name in re.findall(r'^\s+\("([\w-]+)", "', sidebar, re.M):
        if f"{name}.md" not in PAGES:
            problem("site/build.py", f"lists {name}, but there is no docs/{name}.md")


def check_code_map():
    listed = set(re.findall(r"── (\w+\.kt)", PAGES["Architecture.md"]))
    have = {p.name for p in SRC.rglob("*.kt")}
    for name in sorted(have - listed):
        problem("docs/Architecture.md", f"{name} isn't on the code map")
    for name in sorted(listed - have):
        problem("docs/Architecture.md", f"{name} is on the code map, but it doesn't exist")


def check_names():
    """Looks up every `name` in the developer pages in the code, the tests and the build files."""
    files = [p for d in ["app/src", "site", ".github", "tools", "gradle"] for p in (ROOT / d).rglob("*") if p.is_file()]
    files += [p for p in ROOT.iterdir() if p.is_file()] + [ROOT / "app/build.gradle.kts", ROOT / "app/proguard-rules.pro"]
    files = [p for p in files if p.resolve() != Path(__file__).resolve()]
    text = "\n".join(p.read_text(errors="ignore") for p in files if p.suffix in
                     {".kt", ".kts", ".xml", ".yml", ".py", ".sh", ".pro", ".js", ".properties", ".css"} or p.name == ".editorconfig")
    words = set(re.findall(r"\w+", text)) | {p.stem for p in files}
    for page in DEV_PAGES:
        for name in sorted(set(re.findall(r"`([^`\n]+)`", without_code(PAGES[page])))):
            if name in NOT_IN_CODE:
                continue
            if re.fullmatch(r"[\w./-]+/[\w./-]*", name) and not name.startswith("res"):  # a path
                if not any((base / name).exists() for base in [ROOT, SRC, ROOT / "app/src/screens"]) and "." in Path(name).suffix:
                    problem(f"docs/{page}", f"`{name}` doesn't exist")
            elif re.fullmatch(r"\w+\.(kt|kts|py|sh|md|xml|pro)", name):  # a file
                if name not in {p.name for p in files} and name not in PAGES:
                    problem(f"docs/{page}", f"`{name}` doesn't exist")
            elif re.fullmatch(r"[A-Za-z]\w*(\.\w+)*(\(\))?", name):  # a class, function or value
                missing = [w for w in re.findall(r"\w+", name) if w not in words]
                if missing:
                    problem(f"docs/{page}", f"`{name}` isn't in the code ({missing[0]})")


def check_settings():
    screen = (SRC / "ui/SettingsScreen.kt").read_text()
    titles = set(re.findall(r'(?:SwitchRow|SliderRow|ChoiceRow|Row2|LinkRow)\(\s*(?:if \([^)]*\) "[^"]*" else )?"([^"$]+)"', screen))
    described = re.sub(r"\s+", " ", PAGES["Settings.md"])
    for title in sorted(titles):
        if title not in described:
            problem("docs/Settings.md", f'the setting "{title}" isn\'t described')
    known = titles | set(re.findall(r'SectionTitle\("([^"]+)"\)', screen))
    for name, text in PAGES.items():
        flat = re.sub(r"[*`]", "", re.sub(r"\s+", " ", text))
        for path in re.findall(r"(?<![\w›] )Settings › ([A-Z][^.,;:()\"]*)", flat):
            for step in path.split(" › "):
                if not any(step.startswith(k) for k in known):
                    problem(f"docs/{name}", f'"Settings › {path[:50]}": there is no "{step[:40]}" on the Settings screen')


def check_tests_listed():
    for test in sorted(p for d in ["test", "screens"] for p in (ROOT / "app/src" / d).rglob("*Test.kt")):
        if f"`{test.stem}`" not in PAGES["Building-and-testing.md"]:
            problem("docs/Building-and-testing.md", f"{test.stem} isn't in the list of tests")


for check in [check_links, check_pages_listed, check_code_map, check_names, check_settings, check_tests_listed]:
    check()
if problems:
    print("\n".join(problems))
    print(f"\n{len(problems)} thing(s) in the docs don't match the code. See the top of site/check_docs.py for what's checked.")
    sys.exit(1)
print(f"The docs match the code ({len(PAGES)} pages checked).")
