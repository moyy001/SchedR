"""Build a static Pages artifact with a verified, offline Releases fallback. Python 3.11+."""
from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import re
import shutil
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from html.parser import HTMLParser
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / "site"
REPO = "moyy001/SchedR"
URL = "https://github.com/" + REPO
API = "https://api.github.com/repos/" + REPO
PUBLIC = "https://moyy001.github.io/SchedR/"
TAG = re.compile(r"v\d+\.\d+\.\d+")
SHA = re.compile(r"sha256:[0-9a-f]{64}")
NAME = re.compile(r"(?:SchedR[\w.-]+\.(?:apk|zip)|SHA256SUMS\.txt|INSTALL\.md)")
ALLOWED = {".html", ".js", ".css", ".webp", ".png", ".ico", ".svg", ".txt", ".xml"}


def fetch(path: str):
    headers = {"User-Agent": "SchedR-Pages", "Accept": "application/vnd.github+json"}
    if os.environ.get("GH_TOKEN"):
        headers["Authorization"] = "Bearer " + os.environ["GH_TOKEN"]
    if not path.startswith("/releases"):
        raise ValueError("Only the Releases endpoint is used by the site builder")
    request = urllib.request.Request(API + path, headers=headers)
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=25) as response:
                return json.load(response)
        except (urllib.error.URLError, TimeoutError):
            if attempt == 2:
                raise
            time.sleep(1 + 2 * attempt)


def history() -> list[dict]:
    result = []
    for page in range(1, 101):
        values = fetch(f"/releases?per_page=100&page={page}")
        result.extend(values)
        if len(values) < 100:
            break
    return result


def normalize(entries: list[dict], latest: str | None = None) -> list[dict]:
    output, seen = [], set()
    for item in entries:
        tag = item["tag_name"]
        if item.get("draft") or item.get("prerelease") or not TAG.fullmatch(tag) or not item.get("published_at"):
            continue
        if tag in seen:
            continue
        seen.add(tag)
        date = dt.datetime.fromisoformat(item["published_at"]).astimezone(dt.timezone.utc).date()
        assets = []
        for file in item.get("assets", []):
            name = file["name"]
            if not NAME.fullmatch(name) or file.get("state", "uploaded") != "uploaded":
                continue
            digest = file.get("digest") or ""
            assets.append({
                "name": name, "size": int(file["size"]),
                "digest": digest if SHA.fullmatch(digest) else "",
            })
        output.append({
            "tag_name": tag, "published_at": date.isoformat(), "assets": assets,
            "body": str(item.get("body") or "")[:24000],
        })
    output.sort(key=lambda r: (r["tag_name"] == latest, r["published_at"],
                               tuple(map(int, r["tag_name"][1:].split(".")))), reverse=True)
    return output


class Page(HTMLParser):
    def __init__(self):
        super().__init__()
        self.ids = set()
        self.refs = []

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if "id" in attrs:
            if attrs["id"] in self.ids:
                raise ValueError("Duplicate id " + attrs["id"])
            self.ids.add(attrs["id"])
        for key in ("href", "src", "poster", "data-shot"):
            if key in attrs:
                self.refs.append(attrs[key])


def check(out: Path):
    html = (out / "index.html").read_text("utf8")
    page = Page()
    page.feed(html)
    required = {"home", "features", "preview", "download", "changes", "guide"}
    if not required <= page.ids:
        raise ValueError("Missing navigation " + str(required - page.ids))
    for ref in page.refs:
        if ref.startswith("#"):
            if ref[1:] not in page.ids:
                raise ValueError("Missing anchor " + ref)
        elif not ref.startswith("https://"):
            target = (out / urllib.parse.urlsplit(ref).path).resolve()
            if not target.is_relative_to(out.resolve()) or not target.is_file():
                raise ValueError("Missing local resource " + ref)
    for path in out.rglob("*"):
        if path.is_symlink():
            raise ValueError("Unexpected symlink")
        if not path.is_file():
            continue
        if path.suffix not in ALLOWED or path.stat().st_size > 2_000_000:
            raise ValueError("Unexpected asset " + str(path))
        if path.suffix in (".css", ".html", ".js"):
            text = path.read_text("utf8")
            if re.search(r"gh[pousr]_[a-zA-Z0-9]{16,}|github_pat_\w{12,}|-----BEGIN .*PRIVATE KEY", text):
                raise ValueError("Credential-like data in " + str(path))
            for ref in re.findall(r"""url\(['"]?([./][^'")]+)""", text):
                if not (path.parent / ref).is_file():
                    raise ValueError("Missing stylesheet resource " + ref)
    print(f"Site: {len(page.ids)} unique ids, {len(page.refs)} references, "
          f"{sum(p.stat().st_size for p in out.rglob('*') if p.is_file()):,} bytes")


def root_site(owner: str) -> str:
    """The Pages repository for an organization must be <owner>.github.io, in lowercase."""
    if not re.fullmatch(r"[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*", owner) or len(owner) > 39:
        raise ValueError("Use just the GitHub owner name, not a URL or repository path")
    return f"https://{owner.lower()}.github.io/"


def build(out: Path, entries: list[dict], latest: str | None = None, *, pages_owner: str | None = None):
    canonical = root_site(pages_owner) if pages_owner is not None else PUBLIC
    rows = normalize(entries, latest)
    if not rows:
        raise ValueError("No stable Releases. Refusing to deploy an empty download page.")
    if latest and rows[0]["tag_name"] != latest:
        raise ValueError("Latest release missing from snapshot")
    if not any(f["name"].endswith(".apk") and f["size"] > 0 for f in rows[0]["assets"]):
        raise ValueError("No Android package for the latest release")
    if out.resolve() == WEB.resolve() or out.resolve().is_relative_to(WEB.resolve()):
        raise ValueError("Build output must not overlap site sources")
    out.mkdir(exist_ok=True, parents=True)
    if any(out.iterdir()):
        raise ValueError("Use a new, empty output directory")
    for p in WEB.rglob("*"):
        if p.is_symlink():
            raise ValueError("Site must not contain symlinks")
        if p.is_file() and p.suffix in ALLOWED:
            target = out / p.relative_to(WEB)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(p, target)
    # Keep only display data; never dump API responses, authors, permissions or headers.
    json_text = json.dumps(rows, ensure_ascii=True, separators=(",", ":")).replace("<", "\\u003c")
    (out / "catalog.js").write_text("window.SCHEDR_RELEASES=" + json_text + ";\n", encoding="utf8", newline="\n")
    code = rows[0]["tag_name"]
    apk = next(a for a in rows[0]["assets"] if a["name"].endswith(".apk"))
    path = out / "index.html"
    html = path.read_text("utf8").replace("<!-- stable -->GitHub Releases", code + " · 最新正式版")
    html = html.replace('href="' + URL + '/releases/latest" data-apk',
                        'href="' + URL + '/releases/download/' + code + '/' + apk["name"] + '" data-apk')
    path.write_text(html, encoding="utf8", newline="\n")
    # Only the three discovery files contain a deployment origin. Keep source, API and
    # binary download links on the Android repository, including on organization Pages.
    for name, count in (("index.html", 3), ("robots.txt", 1), ("sitemap.xml", 1)):
        item = out / name
        text = item.read_text("utf8")
        if text.count(PUBLIC) != count:
            raise ValueError(f"Check canonical URLs in {name} before publishing")
        if canonical != PUBLIC:
            item.write_text(text.replace(PUBLIC, canonical), encoding="utf8", newline="\n")
    check(out)
    print("Latest:", code, "·", len(rows), "verified stable releases")
    return rows


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--output", type=Path, default=ROOT / "_site")
    cli.add_argument("--history", type=Path, help="Use a local /releases response, no API access")
    cli.add_argument("--expect", help="Do not deploy stale catalog data")
    cli.add_argument("--pages-owner", help="Build for the root of a GitHub user/organization Pages site")
    opts = cli.parse_args()
    if opts.history:
        items, current = json.loads(opts.history.read_text("utf8")), opts.expect
    else:
        current = fetch("/releases/latest")["tag_name"]
        items = history()
    if opts.expect and current != opts.expect:
        sys.exit("Release is not current: " + str(current))
    build(opts.output, items, current, pages_owner=opts.pages_owner)
