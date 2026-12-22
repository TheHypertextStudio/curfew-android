# Release screenshots

One tool takes every screenshot of Curfew for Android that goes on the Play listing, the website or a
press page: `hypertext collateral`, from the Studio's product-standards repository. What it takes is
declared in [`collateral/matrix.json`](../collateral/matrix.json). Each screen in that file is captured
on a phone, a small tablet, a tablet and a foldable, in light and dark.

The [screenshot catalog](SCREENSHOT_CATALOG.md) and the `capture-*-matrix.py` scripts are for reviewing
the interface while it is being built. Don't publish images from them.

## Take a set

```sh
./scripts/collateral plan --version 0.1.0
./scripts/collateral capture --version 0.1.0 --out ~/collateral
./scripts/collateral verify --version 0.1.0 --out ~/collateral
```

Capture from a clean checkout of the release commit, and keep the output outside the repository. The
tool builds the plain debug app, starts each emulator named in the matrix without a window, and stops
it afterwards. It refuses physical devices. The emulators are Android virtual devices named
`listing-pixel_9_pro`, `listing-small_tablet`, `listing-pixel_tablet` and `listing-pixel_9_pro_fold`,
the same ones Docket uses.

Look at every image at full size before using it. `verify` checks that the set is complete and matches
the commit. It can't tell whether a screen looks right.

## What the screens show

`CollateralActivity`, in the debug source set, draws the app's own screens with made-up content. The
person runs the spring fundraiser at Harbor Street Library, the same story the Mac app's captures tell.
The time is 9:41 AM on Tuesday, January 6, 2026, except where a screen belongs to another hour. The
alarm rings at 7:00 AM, the work block has 47 minutes left at 11:13 AM, and the checkpoint arrives at
3:00 PM. History is shown on January 27 so the month has answers in it.

App names on these screens are generic. Never add a real customer, employer or another company's app.

The activity is not in the release build, and only the shell can start it. It reads no alarm,
checkpoint or account on the device, and it starts no alarm or block.

| File                     | Holds                                                         |
| ------------------------ | ------------------------------------------------------------- |
| `CollateralMoment.kt`    | The screens that can be captured, by id                       |
| `CollateralStory.kt`     | The alarm, checkpoints, apps, work blocks and account         |
| `CollateralHistory.kt`   | A month of checkpoint answers                                 |
| `CollateralScreens.kt`   | Pages inside the app shell                                    |
| `CollateralTakeovers.kt` | The ringing alarm, the block screen and the checkpoint prompt |

## Add a screen

Add a `CollateralMoment` and draw it, then add the same id to `collateral/matrix.json`.
`CollateralMomentTest` fails when the two lists differ. A screen that compares against the current time
must use `currentInstant()` or `rememberToday()`, or the capture shows the real date.
