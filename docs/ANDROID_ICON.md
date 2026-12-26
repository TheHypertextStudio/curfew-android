# Android launcher icon

Reader: The Android maintainer changing Curfew branding.
Action: Keep the icon the same as the Mac app's and check it under launcher masks.

The icon is a square window with a white sash, with the sun setting into the sea
behind it. The wall around the window is ivory. It is the light version of the Mac
app's icon.

## Files

| Drawable                     | What it is                                                        |
| ---------------------------- | ----------------------------------------------------------------- |
| `ic_launcher_background.xml` | The ivory wall, `#FCF9F4` at the top to `#EFE9DF`                 |
| `ic_launcher_foreground.xml` | The window: sky, sash, sun and sea, with a thin border            |
| `ic_launcher_monochrome.xml` | The same window as one shape, for icons that follow the wallpaper |
| `ic_notification.xml`        | A small outline of the window for the status bar                  |

Android keeps only the shape of a status bar icon. The launcher window is filled,
so it would show there as a solid block. That is why notifications have their own
drawing.

## Size and position

The source drawing is `scripts/icon-assets/app-icon-window.svg` in the Curfew Mac
repository, 1024 units square. Android draws icons on a 108dp square and launchers
show about 72dp of it. The window is 700 units square in the Mac drawing and is
scaled by 72/1024 and then by 0.98, so that its rounded corners stay inside the
circle every launcher shows.

## Verification

`LauncherIconInstrumentedTest` checks the packaged icons: the sun, sea, sash and
sky colors, the circle every launcher shows, the wall reaching all four edges, the
one-color version, and the status bar outline.

Its `renderLauncherMaskReview` case draws the icon in a circle, a squircle, a
rounded square and a teardrop, in full color and in one color. Other launchers may
use other shapes. Look at that sheet after changing the drawing. A launcher can
keep showing the old icon for a while after an update.

The sizes follow [Android's adaptive icon
guidance](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive).
