# Brand assets

The mark is an **open ring (ensō) with an amber dot** at the opening: the koan is the question,
the dot is the answer you reach yourself. It matches the amber accent used for "running" states
in the UI, so the icon and the app look like one product.

| File | Purpose |
| --- | --- |
| `icon.svg` | Master artwork, 512×512, viewBox `0 0 108 108` |
| `../app/src/main/res/drawable/ic_launcher_foreground.xml` | Adaptive icon foreground |
| `../app/src/main/res/drawable/ic_launcher_monochrome.xml` | Themed icon (Android 13+) |
| `../app/src/main/res/drawable/ic_koan_mark.xml` | In-app mark on onboarding |

## Palette

| Token | Hex | Use |
| --- | --- | --- |
| Background | `#18181B` | icon tile, `surface` |
| Ring | `#E8E8EA` | icon stroke, primary text |
| Amber | `#E3A566` | dot, accent, running state |

## Geometry

- Canvas 108 × 108 (same numbers in the vector drawables).
- Ring: centre `(54, 54)`, radius `26`, stroke `7`, round caps, 46° gap at the top.
- Dot: centre `(54, 26.5)`, radius `5.5`.
- Everything sits inside the adaptive-icon safe zone (central 66 × 66).

## Exporting for a store listing

Google Play needs a 512 × 512 PNG and a 1024 × 500 feature graphic. Do not hand-scale the SVG:

```bash
# rsvg-convert (librsvg) or Inkscape both keep the arcs clean.
rsvg-convert -w 512 -h 512 docs/brand/icon.svg -o icon-512.png
```

Android Studio can also export launcher PNGs: right-click `res` → New → Image Asset, using
`docs/brand/icon.svg` as the source.

## Rules

- Do not put the word "OpenCode" in the icon, name, or a store title.
- Keep the amber dot the only saturated colour.
- Minimum size: 24 dp. Below that, drop the dot and keep the ring.
- Keep at least 25% padding around the ring when placing the mark on other backgrounds.

## Naming check

"Pocket Koan" was checked against GitHub and Google Play on 2026-12-01: no conflicting app
found. Re-check before any store submission, and consider a trademark search in your jurisdiction.
