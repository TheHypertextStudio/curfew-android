# Adaptive icon review

Reader: The Android maintainer reviewing launcher artwork.
Action: Compare the Curfew window under Android launcher masks.

`launcher-icon-review.png` shows the icon in a circle, a squircle, a rounded
square and a teardrop, in full color and in one color. The purple is a sample; a
launcher takes the color from the wallpaper.

`LauncherIconInstrumentedTest` draws it with Android from the packaged icon and
saves it in the app's files folder. This copy came from an Android 16 emulator.
