"""Stage the pinned mod set for independent native client tests (Python 3.10+)."""
import argparse
from hashlib import sha256
from pathlib import Path
import re
from shutil import copyfileobj
from tempfile import TemporaryDirectory
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]


def manifest():
    entries = {}
    for line in (ROOT / "docs/CurseMaven.sha256").read_text(encoding="utf-8").splitlines():
        match = re.fullmatch(r"([0-9a-f]{64})  ([a-z0-9-]+-[0-9]+)-([0-9]+)\.jar", line)
        if not match:
            raise ValueError(f"Invalid manifest entry: {line}")
        digest, slug, version = match.groups()
        if (slug, version) in entries:
            raise ValueError(f"Duplicate artifact: {slug}:{version}")
        entries[slug, version] = digest
    build = (ROOT / "build.gradle").read_text(encoding="utf-8")
    actual = re.findall(r"""(?m)^\s*implementation\s+['"]curse\.maven:([^:'"]+):(\d+)['"]""", build)
    if not entries or sorted(entries) != sorted(actual):
        raise ValueError("Pinned files do not match the default CurseMaven dependencies")
    return entries


def verify(path, expected):
    digest = sha256()
    with path.open("rb") as source:
        while block := source.read(1 << 20):
            digest.update(block)
    if digest.hexdigest() != expected:
        raise ValueError(f"SHA-256 mismatch: {path.name}")


def stage(folder, fetch):
    for (slug, version), expected in manifest().items():
        jar = folder / f"{slug}-{version}.jar"
        if fetch and not jar.exists():
            folder.mkdir(parents=True, exist_ok=True)
            url = f"https://www.cursemaven.com/curse/maven/{slug}/{version}/{jar.name}"
            with TemporaryDirectory(dir=folder) as tmp:
                part = Path(tmp) / jar.name
                with urlopen(url, timeout=60) as source, part.open("xb") as target:
                    copyfileobj(source, target)
                verify(part, expected)
                # Link only the finished, verified inode. Never overwrite user files.
                jar.hardlink_to(part)
        verify(jar, expected)
        print("OK", jar.name, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path, help="directory for Maven-named JARs")
    parser.add_argument("--fetch", action="store_true", help="download missing files only")
    args = parser.parse_args()
    try:
        stage(args.folder, args.fetch)
    except (ValueError, OSError) as error:
        parser.exit(1, f"{error}\n")
