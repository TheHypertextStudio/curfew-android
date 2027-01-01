# Android launcher icon

Reader: The Android maintainer changing Curfew branding.
Action: Keep the icon the same as the Mac app's and check it under launcher masks.

The icon is an arched window with the sun setting into the sea behind it. The wall
around the window is orange. It is the light version of the Mac app's icon.

## Files

| Drawable                     | What it is                                                                            |
| ---------------------------- | ------------------------------------------------------------------------------------- |
| `ic_launcher_background.xml` | The orange wall, `#FFA35C` at the top to `#E8662F` at the bottom                      |
| `ic_launcher_foreground.xml` | The window: sky, sun, sea and their glow, with a thin frame                           |
| `ic_launcher_monochrome.xml` | The sky and sea as solid shapes with an open sun, for icons that follow the wallpaper |
| `ic_notification.xml`        | A small outline of the window for the status bar                                      |

Android keeps only the shape of a status bar icon. The launcher window is filled,
so it would show there as a solid block. That is why notifications have their own
drawing.

## Size and position

The source drawing is `scripts/icon-assets/app-icon-window.svg` in the Curfew Mac
repository, 1024 units square. Android draws icons on a 108dp square and launchers
show about 72dp of it. The window is 642 by 694 units in the Mac drawing and is
scaled by 72/1024, which keeps its lower corners inside the circle every launcher
shows. The wall runs to every edge, because launchers move the layers.

## Verification

`LauncherIconInstrumentedTest` checks the packaged icons: the sun, sea and sky
colors, the circle every launcher shows, the wall reaching the edges, the one-color
version, and the status bar outline.

Its `renderLauncherMaskReview` case draws the icon in a circle, a squircle, a
rounded square and a teardrop, in full color and in one color. Other launchers may
use other shapes. Look at that sheet after changing the drawing. A launcher can
keep showing the old icon for a while after an update.

The sizes follow [Android's adaptive icon
guidance](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive).
