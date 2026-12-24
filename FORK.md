# Fork notes

This repository is a fork of [LawnchairLauncher/lawnchair](https://github.com/LawnchairLauncher/lawnchair). Its changes are the commits of `main` on top of an upstream release. The other documents stay as upstream wrote them, and this file holds where they disagree with it.

Upstream edits its search code regularly, so a change of this fork goes into a new file where it can, and an upstream file only calls it.

## Search

The local search mode finds apps, shortcuts and settings pages by the labels that they show on the screen. A query matches a label anywhere, by its Japanese reading in romaji, by its Chinese reading in pinyin, or by initials. Apps found only by their package names come last. `modules/labelsearch` holds the matching rules and has no dependency on the launcher, and `LabelSearch.kt` feeds it from the launcher.

- Pinyin accepts every reading of each character, since picking one by context gives wrong readings for app names, such as `yin xing` for 银行.
- The Japanese dictionary adds about 13 MB to the APK, and takes tens of megabytes of memory while it is loaded. The launcher process stays alive, so the dictionary is loaded only to read new names and is released afterwards.
- The Fuzzy search option shows the approximate matches of upstream only when no app matches otherwise. They often include unrelated apps, and a second app result would hide the shortcuts of the only matching app.
- The app-only search mode keeps the matching of upstream.

## Frozen apps

An app that is disabled as a whole, for example by [Hail](https://github.com/aistra0528/Hail), appears in the drawer, on the home screen and in search like an enabled one, with a snowflake badge on its icon. Opening it enables it first. `FrozenApps.kt` holds the lookups that also return these apps, and an upstream file calls it wherever it would ask `LauncherApps`, which hides them.

- Enabling an app needs the permission `CHANGE_COMPONENT_ENABLED_STATE`, which only a privileged app can hold. QuickSwitch installs the launcher as one and allows the permissions that the APK declares at that time, so run it again after installing an APK that declares a new one. While the permission is missing, frozen apps are still shown and opening one only explains the problem, since hiding them would delete their home screen icons for good.
- Disabled system apps are left out of the drawer and search, since they were usually turned off by the ROM or to get rid of them. Their home screen icons stay.
- The system drops the shortcuts and widgets of an app when it is disabled, so they also disappear from the home screen.
- A frozen app is a real `LauncherActivityInfo`, built with a hidden constructor, so the icon cache, icon packs and custom names treat it like any other app. The constructor can change with an Android release. On a release where it differs, frozen apps disappear from the drawer and search, and their home screen icons stay but cannot open them, so check its arguments when a new release comes out. Its signature is in the `framework.jar` of a device.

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
