# Curfew Android captures

- 010–012: Compose renders from the PR 61 screenshot catalog (not the Pixel): block screen, work-block sources, Advanced Protection card.
- 013–015: Pixel 8 Pro, PR 61 build, Advanced Protection on: protection card, work-block sources, add-window dialog with one-line Starts/Ends buttons.
- 016–019: Pixel, slower-mode build, Advanced Protection on: slower-mode card; YouTube covered by the block screen; 14 s recording (YouTube then Chrome blocked, Phone/Maps/Settings open); 5 fps frame strip showing YouTube visible ~0.4 s and Chrome ~0.6 s before the block screen.
- 020–022: Pixel reboot test in slower mode: YouTube blocked before reboot; after `adb reboot` the boot receiver restarted the service (~70 s after boot) and YouTube is still blocked; block notification back in the shade.
- 023: Pixel after the second reboot test (12:27 PT). The block came back 70 s after unlock through `BOOT_COMPLETED`, because the early direct-boot start crashed in Hilt injection. The fix is committed, and the next reboot will measure unlock-to-block again.
- 024–026: Catalog renders from the slower-mode branch, made while the Pixel was locked to another thread: the "Start now" card in the new wording, bedtime active in plain words (dark), and the work-block list in slower mode.
- 027–031: Catalog renders of the redesigned block screen: phone portrait light and dark, phone landscape dark, tablet portrait light, tablet landscape light.
- 032: Pixel, "Start now" card with the new wording.
- 033: Pixel, the new block screen over YouTube (dark, real app icons). YouTube's picture-in-picture window keeps playing over it, a known gap that slower mode cannot close yet.
- 034: Pixel after "Back to work" with no allowed app used recently: Home.
- 035–036: Pixel, the block screen with the audio-focus change. YouTube's media session reads STOPPED and no picture-in-picture window appears (14 s recording).
- 037: render, Save code after a save. The button itself shows a check and "Saved", then returns to "Save code" after three seconds.
- 038: render, Start now with Material Symbols Rounded icons and full-width "Start bedtime · 8 hours" and "Start focus · 1 hour".
- 039: render, card titles with icons and app rows with icons. Renders show the first-letter fallback because the renderer has no installed apps. The Pixel shows real launcher icons.
- 040: render, the full-screen app picker with search, category chips, chosen apps pinned, then "Most used this week", then all apps.
- 041: render, the Bedtime picker with "All video apps" chosen. Netflix, Twitch and YouTube are covered by the category.
- 042: Pixel, Bedtime & focus with the new one-line "Apps to interrupt" row (app picker branch, PR 65).
- 043: Pixel, the full-screen picker with real launcher icons and "Most used this week" from real usage.
- 044: render, Bedtime apps after the feedback pass: pill search, "Blocked at bedtime · 4" first, "Streaming" tags, then category rows with each category's apps.
- 045: Pixel, the Bedtime picker after the feedback pass, with real app icons.
- 046: Pixel, "All streaming apps" chosen: Google TV and YouTube carry a "Streaming" tag. The Social media row shows Meet and Watch, because those apps declare that category.

## android-047 · picker categories with the dashed + slot (render, PR 65 a702edf)

The explanatory paragraphs are gone. Each category ends with a dashed + for apps installed later; long-press shows the tooltip. Meet and watch apps no longer count as Social media.
