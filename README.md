<p align="center">
  <img src="docs/logo.png" width="180" alt="StudyLite logo">
</p>

<p align="center">
  A light Android app for the Moodle sites students in Gaza already use.<br>
  Your courses, what is due, course material and your account, in Arabic first.
</p>

<p align="center">
  <a href="../../releases/latest/download/StudyLite.apk"><img src="https://img.shields.io/badge/Download-Android%20APK-1565C0?style=for-the-badge&logo=android&logoColor=white" alt="Download the Android APK"></a>
</p>

<p align="center">
  <img src="docs/screenshots/home-ar.png" width="200" alt="Home screen in Arabic: notifications, calendar and the work you have to do">
  <img src="docs/screenshots/course-ar.png" width="200" alt="A course in Arabic: its sections and activities">
  <img src="docs/screenshots/colleges-ar.png" width="200" alt="Choose your college from a list with logos">
</p>

## Built for old phones and weak networks

- Runs on Android 5 and newer.
- Opens offline with what it saved last time.
- Uses little data. You can set downloads to Wi-Fi only, and the Me tab shows how much internet the app has used.
- No site address to type: Gaza colleges are listed by name and logo.
- If your sign-in expires, your saved courses stay. Sign in again and carry on.
- On a shared phone, when a different student signs in, the previous student's saved files are deleted first.
- Updates install from inside the app. You see what is new, the download shows how many MB are left and the speed,
  and a cut download continues from where it stopped.

Messages, notifications and the calendar are coming.

## Install

1. Tap **Download** above on your phone.
2. Open the downloaded file. If Android asks to allow installs from your browser or from unknown sources, allow
   it. It asks only the first time.
3. On many phones Google Play Protect now shows **App scan recommended**, because StudyLite is not on Google Play.
   Tap **More details**, then **Install without scanning**. If the install stops once after that, tap Install again.
4. If you see **Harmful app blocked** instead, Google's automatic scan has flagged StudyLite. We are asking Google
   to review it. The app's full source code is in this repository, so anyone can check what it does. To install it
   anyway, tap **More details**, then **Install anyway**.
5. Open StudyLite, pick your college and sign in with the username and password you use on your college's site.

<p align="center">
  <img src="docs/screenshots/install/play-protect-scan.png" width="260" alt="Play Protect: App scan recommended. Under More details: Install without scanning">
  <img src="docs/screenshots/install/play-protect-blocked.png" width="260" alt="Play Protect: Harmful app blocked. Under More details: Install anyway">
</p>

**Updates:** when a new version is out, StudyLite shows it at the top of Home. Tap **Update now**, then
**Download update**. The first time, Android asks you to allow StudyLite to install apps: tap **Settings**, turn it
on, come back and tap **Install the update**. Your sign-in and saved courses stay.

StudyLite works only where your college allows mobile sign-in, the same setting the official Moodle app needs.
It is not made by Moodle.

## More screenshots

<p align="center">
  <img src="docs/screenshots/home-en.png" width="200" alt="Home screen in English">
  <img src="docs/screenshots/course-en.png" width="200" alt="A course in English with a section opened">
  <img src="docs/screenshots/me-en.png" width="200" alt="Me tab: account, Wi-Fi only downloads and internet used">
  <img src="docs/screenshots/update-ar.png" width="200" alt="Update page while downloading: MB done and speed">
</p>

Screenshots use the public Moodle demo site, not a real student's account.

All versions are on the [Releases](../../releases) page.

## For developers

Needs JDK 17, the Android SDK and Gradle 8.11:

```
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Unit tests: `gradle testDebugUnitTest`.

### License

GPL-3.0. See [LICENSE](LICENSE).

The college and university logos in `app/src/main/res/drawable-nodpi` belong to their institutions and are
used only to help students find their school. They are not covered by the GPL.
