# Bit by Bit

An offline Android weight tracker. Every pound you lose turns over a tile on a colorful board.

## Build it

Open this folder in Android Studio and press Run, or from a terminal with the Android SDK installed:

    ./gradlew assembleDebug

The APK lands in `app/build/outputs/apk/debug/`. To install over an app that's already on your phone and keep its data, put your copy of `test-key.keystore` in this folder first. It isn't in the repo. Without it the project still builds, but Android will ask you to uninstall the old app first, so save a backup before you do. For Google Play, create your own upload key (Build > Generate Signed App Bundle) and keep it out of the repo.

## Where things are

- `web/index.src.html`: every screen and all the logic. Edit this one.
- `build_web.py`: run it after an edit. It embeds the font and writes `app/src/main/assets/index.html`.
- `app/src/main/java/.../Reminder.java`: the weekly weigh-in notification.
- `app/src/main/java/.../AutoBackup.java`: keeps one backup file up to date in the place you picked.
- `app/src/main/java/.../BoardWidget.java`: the home screen widget. The page draws its picture.
- `app/src/main/java/.../MainActivity.java`: storage, the Save and Open windows, and system bar sizes.

The app name is in `res/values/strings.xml`. The package name is `com.tocfm.bit2bit`. It can't change after the first Google Play upload.

Font: Outfit, under the SIL Open Font License (`web/OUTFIT-LICENSE.txt`).
