# Android launcher icon

Reader: The Android maintainer changing Curfew branding.
Action: Keep the icon the same as the Mac app's and check it under launcher masks.

The icon is the sky in the last minutes before curfew. The sun rests on the
horizon and the sky steps away from it in flat bands. It is the light version of
the Mac app's icon.

## Files

| Drawable                     | What it is                                                         |
| ---------------------------- | ------------------------------------------------------------------ |
| `ic_launcher_background.xml` | The far sky, `#4C3C8C`                                             |
| `ic_launcher_foreground.xml` | Three bands, the ground and the sun                                |
| `ic_launcher_monochrome.xml` | The same sunset as one shape, for icons that follow the wallpaper  |
| `ic_notification.xml`        | The sun over a line for the status bar, like the Mac menu bar icon |

Android keeps only the shape of a status bar icon. The launcher drawing is
filled, so it would show there as a solid block. That is why notifications have
their own drawing.

## Size and position

The source drawings are `scripts/icon-assets/app-icon-sky.svg` and
`app-icon-sun.svg` in the Curfew Mac repository, 1024 units square. Android draws
icons on a 108dp square and launchers show about 72dp of it, so the drawing is
scaled by 72/1024 and centered. The ground and the far sky run to every edge,
because launchers move the layers.

## Verification

`LauncherIconInstrumentedTest` checks the packaged icons: every color, the ground
reaching the edges, the sun staying inside the circle every launcher shows, the
one-color version, and the status bar icon.

Its `renderLauncherMaskReview` case draws the icon in a circle, a squircle, a
rounded square and a teardrop, in full color and in one color. Other launchers may
use other shapes. Look at that sheet after changing the drawing. A launcher can
keep showing the old icon for a while after an update.

The sizes follow [Android's adaptive icon
guidance](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive).
