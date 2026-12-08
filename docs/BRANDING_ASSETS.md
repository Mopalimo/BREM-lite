# BREM Lite branding asset

BREM Lite uses **one owner-supplied image only**. Do not generate a replacement logo, create a separate launcher-icon source image, or add text-only artwork.

## Single image

- Source filename: `brem_logo.png`
- Android resource destination: `app/src/main/res/drawable-nodpi/brem_logo.png`
- Preferred format: PNG; transparent background is recommended but not required.
- Preferred canvas: 1200 x 600 px (landscape), with the complete artwork inside safe margins.
- Reuse this same image on splash/welcome, lender dashboard, customer dashboard and About screen.
- Render with `ContentScale.Fit`; do not crop, stretch, or recolor it.

If the same artwork is later reused for the Android launcher icon, derive the launcher resources from this one source image and check Android adaptive-icon safe-zone cropping. Do not request a second image from the owner.

## Handover

The owner will upload `brem_logo.png` to `app/src/main/res/drawable-nodpi/` or attach it in the project chat for integration. After it is available, check dimensions, transparency, legibility and safe-zone cropping before wiring it into the app. Do not commit blank or fabricated PNG files as substitutes.
