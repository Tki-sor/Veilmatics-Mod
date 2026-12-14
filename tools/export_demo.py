"""Embed the four alpha.5 client captures in an offline walkthrough."""
from base64 import b64encode
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    page = Path(__file__).with_name("dashboard") / "demo.html"
    html = page.read_text(encoding="utf-8")
    for name in ("build", "production", "combat", "complete"):
        image = ROOT / "docs/screenshots" / f"demo-{name}.png"
        url = "data:image/png;base64," + b64encode(image.read_bytes()).decode("ascii")
        html = html.replace(f"../../docs/screenshots/{image.name}", url)
    output = ROOT / "build/Veilmatics-Demo.html"
    output.parent.mkdir(exist_ok=True)
    output.write_text(html, encoding="utf-8")
    print(output)


if __name__ == "__main__":
    main()
