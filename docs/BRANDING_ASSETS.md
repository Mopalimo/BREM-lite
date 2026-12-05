# BREM Lite branding assets

The official logo and launcher icon are supplied by the project owner. Do not replace them with generated artwork or text-only placeholders.

## App logo

- Source filename to provide: `brem_logo.png`
- Android resource destination: `app/src/main/res/drawable-nodpi/brem_logo.png`
- Preferred format: PNG with transparent background
- Preferred canvas: 1200 x 600 px (landscape); keep the full logo inside safe margins.
- Intended use: splash/welcome, lender dashboard, customer dashboard and About screen.
- Render with `ContentScale.Fit`; do not crop or stretch.

## Launcher icon

- Source filename to provide: `brem_icon.png`
- Preferred source canvas: 1024 x 1024 px, square PNG.
- Android adaptive icon destinations will be generated from the supplied artwork:
  - `app/src/main/res/drawable-nodpi/ic_launcher_foreground.png`
  - `app/src/main/res/drawable/ic_launcher_background.xml` (or supplied background asset)
  - `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- Keep important artwork within the central adaptive-icon safe zone; Android launchers may mask the outer edges into different shapes.
- The manifest will reference the adaptive icon after the real artwork is supplied and checked.

## Handover

Place the two supplied images in the repository using the paths above (or send them in the project chat for integration). Check dimensions, transparency, legibility at small sizes and safe-zone cropping before wiring them into the app. Do not commit blank or fabricated PNG files as substitutes.
