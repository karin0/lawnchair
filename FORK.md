# Fork notes

This repository is a fork of [LawnchairLauncher/lawnchair](https://github.com/LawnchairLauncher/lawnchair). Its changes are the commits of `main` on top of an upstream release. The other documents stay as upstream wrote them, and this file holds where they disagree with it.

Upstream edits its search code regularly, so a change of this fork goes into a new file where it can, and an upstream file only calls it.

## Search

The local search mode finds apps, shortcuts and settings pages by the labels that they show on the screen. A query matches a label anywhere, by its Japanese reading in romaji, by its Chinese reading in pinyin, or by initials. Apps found only by their package names come last. `modules/labelsearch` holds the matching rules and has no dependency on the launcher, and `LabelSearch.kt` feeds it from the launcher.

- Pinyin accepts every reading of each character, since picking one by context gives wrong readings for app names, such as `yin xing` for 银行.
- The Japanese dictionary adds about 13 MB to the APK, and takes tens of megabytes of memory while it is loaded. The launcher process stays alive, so the dictionary is loaded only to read new names and is released afterwards.
- The Fuzzy search option shows the approximate matches of upstream only when no app matches otherwise. They often include unrelated apps, and a second app result would hide the shortcuts of the only matching app.
- The app-only search mode keeps the matching of upstream.

## Building

The release build has its own application id, so that it can be installed beside the official one.

The build needs JDK 21, an Android SDK with the platform and build tools that `build.gradle` names, and the submodules.

```bash
git submodule update --init --recursive
echo 'sdk.dir=/path/to/android-sdk' > local.properties
./gradlew spotlessCheck :modules:labelsearch:testDebugUnitTest assembleLawnWithQuickstepGithubRelease
```

These tasks must pass before a commit, and `./gradlew spotlessApply` fixes the formatting. The release variant is the one to check, since only it runs R8. The build signs the APK with the key that `keystore.properties` describes, and falls back to the debug key of the machine without that file, so an APK built without it cannot update one signed with another key.

## Commit series

Keep the commits of the fork few and complete, since each one is replayed on every upstream release. Fold a correction into the commit that introduced the code, and add a commit only for a change with a purpose of its own.

## Rebasing onto upstream

Rebase onto the tag of an upstream release rather than the tip of its development branch, which receives many commits in the weeks around a release.

```bash
git remote add upstream https://github.com/LawnchairLauncher/lawnchair
git fetch upstream --tags
git rebase <tag>
git submodule update --init --recursive
```
