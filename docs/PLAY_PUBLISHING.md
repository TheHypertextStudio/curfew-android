# Play internal publishing

Curfew ships its `gms` distribution to Google Play. The `plain` distribution never goes to Play. Curfew uses the shared Studio pipeline for this, so it signs, uploads and promotes the same way as every other Studio Android app. No workflow, Gradle plugin or script in this repository handles Play.

## What `studio.yaml` declares

The `app` component declares four facts:

- `distribution: play` makes every push to `main` build a Play candidate.
- `release_variant: gmsRelease` makes that candidate run `bundleGmsRelease` and take the one bundle under `app/build/outputs/bundle/gmsRelease`.
- `sideload_variant: plainRelease` makes the same candidate also build the `plain` APK, signed with the upload key and carrying the same version, for people who install Curfew directly. It is saved with the candidate and never goes to Play.
- `hold: true` keeps the candidate away from Play. The candidate still builds the bundle and records it, but the pipeline uploads nothing to the internal track and skips the app on promotion.

While the upload key does not exist, the held candidate builds an unsigned bundle and records it with `signed: false`, so `main` stays green.

## How a release runs once the hold is lifted

1. A push to `main` builds the gms bundle. The pipeline sets the version code from the candidate build number and the version name from the candidate version, and signs the bundle with the upload key.
2. The candidate uploads that bundle to the Play internal track.
3. The owner reviews the candidate and promotes it with `./run release promote`, which moves the same bundle to the production track.

`TheHypertextStudio/release-engineering` documents each step in `docs/standard.md` under Distribution.

## One-time setup

Only the owner can do these steps, because they need Play Console, Google Cloud and the signing key.

1. Create the app `studio.hypertext.curfew` in Play Console with Play App Signing on. Complete the store listing, content rating, data safety, target audience, and the alarm, full-screen intent and media playback declarations in [PLAY_POLICY.md](PLAY_POLICY.md). Add testers to the internal track.
2. Create an upload key and add it to the repository's `staging` environment as the secrets `ANDROID_UPLOAD_KEYSTORE_BASE64`, `ANDROID_UPLOAD_KEYSTORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS` and `ANDROID_UPLOAD_KEY_PASSWORD`.
3. Upload the first signed bundle by hand, because Play's API cannot create an app's first release.
4. Give the pipeline access to Play. Set the repository variables `STUDIO_STAGING_WIF_PROVIDER` and `STUDIO_STAGING_SERVICE_ACCOUNT` to the Studio workload identity provider and the Play publishing service account. In Play Console under **Users and permissions**, give that account **Release apps to testing tracks** and **View app information** on Curfew.
5. Remove `hold: true` from `studio.yaml`.
