# Store release (automatic)

Merging the release-please PR creates the `app-vX.Y.Z` GitHub release, then
[`store-release.yml`](../../../.github/workflows/store-release.yml):

- **Android** — EAS build, submitted to the Play Store _production_ track;
- **iOS** — EAS build, uploaded to App Store Connect, then submitted for review
  by fastlane (released automatically once approved).

`versionCode` / `CFBundleVersion` are managed and incremented by EAS. To replay a
release: _Actions → store-release → Run workflow_ with the tag.

One-time setup:

1. GitHub secrets: `EXPO_TOKEN`, `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8`
   (content of the `.p8` file).
2. `eas credentials`: assign a Google Play service account key (Android) and an
   App Store Connect API key (iOS submit) to the project.
3. `eas build:version:set` for both platforms, with a value at least equal to the
   last build number uploaded to the store.
4. Optional: add required reviewers to the `stores` GitHub environment to approve
   each publication.

The release notes and listing languages live in
[`fastlane/Fastfile`](../fastlane/Fastfile).
