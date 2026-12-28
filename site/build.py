#!/usr/bin/env python3
"""
Builds the Vigil website (copied from Aquilo's site builder) into _site/.

    pip install markdown
    python site/build.py            # writes _site/
    python -m http.server -d _site  # preview at http://localhost:8000

Pages:
  index.html        landing page (site/pages/index.html)
  download.html     latest release + every release, from the GitHub API
  changelog.html    CHANGELOG.md
  privacy.html      site/pages/privacy.md
  wiki/*.html       every file in docs/ (Home.md becomes wiki/index.html)

Release data comes from the GitHub API at build time. Set GITHUB_TOKEN to avoid the
anonymous rate limit (the workflow does this). If the API can't be reached, the pages still
build and just link to the GitHub releases page.
"""
import html
import json
import os
import re
import shutil
import sys
import urllib.request
from datetime import datetime
from pathlib import Path

import markdown

ROOT = Path(__file__).resolve().parent.parent
SITE = ROOT / "site"
OUT = ROOT / "_site"
REPO = os.environ.get("GITHUB_REPOSITORY", "lionblaze55/vigil")
REPO_URL = f"https://github.com/{REPO}"

# The wiki's two parts, with their pages in reading order: file name (in docs/) and the title shown in
# the sidebar. A new page in docs/ goes in here, and in the list in docs/Home.md.
WIKI_PARTS = [
    ("User guide", [
        ("Home", "Overview"),
        ("Getting-started", "Getting started"),
        ("Live-view", "Live view"),
        ("Listening-and-talk", "Listening and talk"),
        ("Motion-recording", "Motion recording"),
        ("Settings", "Settings"),
        ("Amcrest-IP4M-1041B", "Amcrest IP4M-1041B"),
        ("Other-cameras", "Other cameras"),
        ("Updates-and-data", "Updates and your data"),
        ("Troubleshooting", "Troubleshooting"),
    ]),
    ("Developer guide", [
        ("Developer-guide", "Start here"),
        ("Architecture", "Code map"),
        ("How-it-works", "How it works"),
        ("Making-changes", "Making changes"),
        ("Talking-to-cameras", "Talking to cameras"),
        ("Finding-problems", "Finding problems"),
        ("Building-and-testing", "Building and testing"),
        ("Releasing", "Releasing"),
        ("Upkeep", "Upkeep"),
        ("Your-own-version", "Your own version"),
        ("Glossary", "Glossary"),
    ]),
]
WIKI = [p for _, pages in WIKI_PARTS for p in pages]


# ---------------------------------------------------------------------------------------------
# Releases

def fetch_releases():
    req = urllib.request.Request(f"https://api.github.com/repos/{REPO}/releases?per_page=50",
                                 headers={"Accept": "application/vnd.github+json", "User-Agent": "vigil-site"})
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            data = json.load(r)
    except Exception as e:  # offline, rate limited, no releases yet
        print(f"note: couldn't load releases ({e}); building without them", file=sys.stderr)
        return []
    out = []
    for rel in data:
        if rel.get("draft"):
            continue
        apk = next((a for a in rel.get("assets", []) if a["name"].endswith(".apk")), None)
        out.append({
            "tag": rel["tag_name"],
            "version": rel["tag_name"].lstrip("v"),
            "name": rel.get("name") or rel["tag_name"],
            "date": datetime.strptime(rel["published_at"], "%Y-%m-%dT%H:%M:%SZ"),
            "body": rel.get("body") or "",
            "url": rel["html_url"],
            "prerelease": rel.get("prerelease", False),
            "apk": apk["browser_download_url"] if apk else None,
            "apk_name": apk["name"] if apk else None,
            "size": apk["size"] if apk else 0,
        })
    return out


def mb(n):
    return f"{n / 1_048_576:.1f} MB"


def nice_date(d):
    return f"{d:%B} {d.day}, {d.year}"


# ---------------------------------------------------------------------------------------------
# Markdown

MD_EXT = ["tables", "fenced_code", "toc", "sane_lists", "attr_list"]


def md(text):
    return markdown.markdown(text, extensions=MD_EXT, extension_configs={"toc": {"permalink": "#"}})


def fix_links(page_html, in_wiki):
    """Points .md links at the generated pages, and source paths at the GitHub repo."""
    names = {name for name, _ in WIKI}

    def repl(m):
        href = m.group(1)
        if re.match(r"^[a-z]+:|^#", href):
            return m.group(0)
        path, _, anchor = href.partition("#")
        anchor = f"#{anchor}" if anchor else ""
        stem = Path(path).stem
        if path.endswith(".md") and stem in names:
            target = ("" if in_wiki else "wiki/") + ("index" if stem == "Home" else stem) + ".html"
            return f'href="{target}{anchor}"'
        if path.endswith("CHANGELOG.md"):
            return f'href="{"../" if in_wiki else ""}changelog.html{anchor}"'
        # Anything else is a file in the repo. Wiki links are relative to docs/.
        import posixpath
        clean = posixpath.normpath(posixpath.join("docs", path)) if in_wiki else posixpath.normpath(path)
        kind = "tree" if clean.endswith("/") or "." not in posixpath.basename(clean) else "blob"
        return f'href="{REPO_URL}/{kind}/main/{clean}{anchor}"'

    page_html = re.sub(r'href="([^"]+)"', repl, page_html)
    # Images in docs/ point at ../site/assets/ (so they show on GitHub too); on the site that's assets/.
    return page_html.replace('src="../site/assets/', f'src="{"../" if in_wiki else ""}assets/')


def first_heading(text, fallback):
    m = re.search(r"^#\s+(.+)$", text, re.M)
    return m.group(1).strip() if m else fallback


def strip_first_heading(text):
    return re.sub(r"^#\s+.+\n", "", text, count=1)


# ---------------------------------------------------------------------------------------------
# Template

TEMPLATE = (SITE / "template.html").read_text()


def page(out_rel, title, body, active="", description="", extra_head=""):
    depth = out_rel.count("/")
    base = "../" * depth
    doc = (TEMPLATE
           .replace("{{body}}", body)
           .replace("{{title}}", html.escape(title))
           .replace("{{description}}", html.escape(description or "A free, open-source camera app for Android: watch, listen, talk, pan and record your own IP cameras."))
           .replace("{{base}}", base)
           .replace("{{repo}}", REPO_URL)
           .replace("{{extra_head}}", extra_head)
           .replace("{{year}}", str(datetime.now().year)))
    for key in ["home", "wiki", "download", "changelog"]:
        doc = doc.replace("{{active_" + key + "}}", ' aria-current="page"' if key == active else "")
    target = OUT / out_rel
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(doc)


# ---------------------------------------------------------------------------------------------
# Pages

def build_index(releases):
    latest = next((r for r in releases if not r["prerelease"]), None)
    body = (SITE / "pages" / "index.html").read_text()
    if latest and latest["apk"]:
        button = (f'<a class="btn primary" href="{latest["apk"]}" data-latest-apk>'
                  f'Download <span data-latest-version>{latest["version"]}</span></a>')
        meta = (f'<span data-latest-meta>APK · {mb(latest["size"])} · {nice_date(latest["date"])}</span>')
    else:
        button = f'<a class="btn primary" href="{REPO_URL}/releases/latest" data-latest-apk>Download</a>'
        meta = '<span data-latest-meta>APK from GitHub releases</span>'
    body = body.replace("{{download_button}}", button).replace("{{download_meta}}", meta)
    page("index.html", "Vigil · camera app for Android", body, "home")


def build_download(releases):
    latest = next((r for r in releases if not r["prerelease"]), None)
    parts = ['<section class="wrap narrow prose-page">', "<h1>Download</h1>"]
    if latest:
        parts.append(f'''
<div class="release-card latest">
  <div class="release-head">
    <div>
      <p class="eyebrow">Latest version</p>
      <h2>Vigil {html.escape(latest["version"])}</h2>
      <p class="muted">{nice_date(latest["date"])}{" · " + mb(latest["size"]) if latest["apk"] else ""}</p>
    </div>
    {f'<a class="btn primary" href="{latest["apk"]}">Download APK</a>' if latest["apk"] else ""}
  </div>
  <div class="prose">{md(latest["body"])}</div>
</div>''')
    else:
        parts.append(f'<p>Releases are published on <a href="{REPO_URL}/releases">GitHub</a>.</p>')

    parts.append('''
<h2>Installing</h2>
<ol>
  <li>Download the APK on your phone.</li>
  <li>Open it. Android asks once if your browser may install apps. Allow it.</li>
  <li>Updates install over the top and keep your cameras, settings and clips.</li>
</ol>
<p class="muted">Needs Android 8.0 or newer. No Google Play Services required.</p>''')

    older = [r for r in releases if r is not latest]
    if older:
        parts.append("<h2>Earlier versions</h2>")
        for r in older:
            parts.append(f'''
<details class="release-card">
  <summary><span><strong>{html.escape(r["version"])}</strong>{" · pre-release" if r["prerelease"] else ""}</span>
    <span class="muted">{nice_date(r["date"])}</span></summary>
  <div class="prose">{md(r["body"])}</div>
  {f'<p><a href="{r["apk"]}">{html.escape(r["apk_name"])}</a> · {mb(r["size"])}</p>' if r["apk"] else ""}
</details>''')
    parts.append(f'<p class="muted small">Every release and its checksum is on <a href="{REPO_URL}/releases">GitHub</a>.</p>')
    parts.append("</section>")
    page("download.html", "Download · Vigil", "\n".join(parts), "download")


def build_changelog():
    text = (ROOT / "CHANGELOG.md").read_text()
    body = f'<section class="wrap narrow prose-page"><div class="prose">{fix_links(md(text), False)}</div></section>'
    page("changelog.html", "Changelog · Vigil", body, "changelog")


def build_privacy():
    text = (SITE / "pages" / "privacy.md").read_text()
    body = f'<section class="wrap narrow prose-page"><div class="prose">{md(text)}</div></section>'
    page("privacy.html", "Privacy · Vigil", body)


def wiki_href(name):
    return "index.html" if name == "Home" else f"{name}.html"


def wiki_nav(current):
    """The sidebar: each part with its pages, the current page marked."""
    out = []
    for part, pages in WIKI_PARTS:
        out.append(f'<p class="eyebrow">{html.escape(part)}</p>')
        for name, label in pages:
            mark = ' aria-current="page"' if name == current else ""
            out.append(f'<a href="{wiki_href(name)}"{mark}>{html.escape(label)}</a>')
    return "\n    ".join(out)


def wiki_pager(name):
    """Links to the previous and next page of the same part."""
    pages = next(pages for _, pages in WIKI_PARTS if name in dict(pages))
    i = [n for n, _ in pages].index(name)
    links = []
    if i > 0:
        links.append(f'<a href="{wiki_href(pages[i - 1][0])}">← {html.escape(pages[i - 1][1])}</a>')
    if i < len(pages) - 1:
        links.append(f'<a class="next" href="{wiki_href(pages[i + 1][0])}">{html.escape(pages[i + 1][1])} →</a>')
    return f'<nav class="pager" aria-label="Previous and next page">{"".join(links)}</nav>'


def build_wiki():
    for name, label in WIKI:
        text = (ROOT / "docs" / f"{name}.md").read_text()
        title = first_heading(text, label)
        body = f'''
<div class="wrap wiki">
  <a class="all-pages" href="#wiki-pages">All wiki pages ↓</a>
  <nav class="wiki-nav" id="wiki-pages" aria-label="Wiki pages">
    {wiki_nav(name)}
  </nav>
  <article class="prose">
    {fix_links(md(text), True)}
    {wiki_pager(name)}
    <p class="edit"><a href="{REPO_URL}/edit/main/docs/{name}.md">Edit this page on GitHub</a></p>
  </article>
</div>'''
        page(f"wiki/{wiki_href(name)}", f"{title} · Vigil wiki", body, "wiki")


def main():
    if OUT.exists():
        shutil.rmtree(OUT)
    OUT.mkdir()
    shutil.copytree(SITE / "assets", OUT / "assets")
    (OUT / ".nojekyll").write_text("")
    releases = fetch_releases()
    build_index(releases)
    build_download(releases)
    build_changelog()
    build_privacy()
    build_wiki()
    print(f"built {sum(1 for _ in OUT.rglob('*.html'))} pages into {OUT}")


if __name__ == "__main__":
    main()
