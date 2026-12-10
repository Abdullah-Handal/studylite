# StudyLite

A light Android app for the Moodle sites students in Gaza already use: your courses, what is due, course
material and your account, in Arabic first. Messages, notifications and the calendar are coming.

Built for old phones and weak, often cut networks:

- Runs on Android 5 and newer.
- Opens offline with what it saved last time.
- Uses little data, and can be set to download on Wi-Fi only.
- No site address to type: Gaza colleges are listed by name.

StudyLite is not made by Moodle. It talks to your school's Moodle site through the same web services the
official Moodle app uses, so it works only where the school allows mobile sign-in.

## Download

Get the latest APK from [Releases](../../releases/latest).

## Build

Needs JDK 17, the Android SDK and Gradle 8.11:

```
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## License

GPL-3.0. See [LICENSE](LICENSE).

The college and university logos in `app/src/main/res/drawable-nodpi` belong to their institutions and are
used only to help students find their school. They are not covered by the GPL.
