# ITU Diary Keeper

An attendance keeper and study app for Istanbul Technical University students, for Android and iOS.
It is unofficial and not affiliated with the university.

- **Program**: import the weekly schedule from Kepler (OBS), or build it by picking CRNs without signing in.
- **Today and attendance**: mark each class attended, missed or cancelled. Every course shows its absence rate against its limit and warns near it. A morning notification on class days asks you to log attendance.
- **Location check-in** (off by default): around the middle of a class, asks "Are you in Data Structures?" if the phone is near its building. Only tapping Yes records anything.
- **Syllabus**: topics from Ninova where a course lists them, plus your own, ticked off as you study.
- **Deadlines**: finals from Kepler, homework from Ninova, and your own exams, quizzes and homework, each with reminders.
- **Notes**: folders per course for written notes and imported files, with search across them and your Ninova course files.

Everything is stored on the phone; there is no server. The ITU password is kept in EncryptedSharedPreferences
(Android Keystore) or the iOS Keychain and is sent only to `girisv3.itu.edu.tr`. The interface is in Turkish or
English, following the phone.

## Setup

You need JDK 17 or newer. For Android, also the Android SDK (platform 36), found through `ANDROID_HOME` or a
`local.properties` file with `sdk.dir=...`. For iOS, a Mac with Xcode 26 or newer.

Run the unit tests:

```bash
./gradlew :composeApp:testDebugUnitTest
```

Build the Android app, which ends up in `composeApp/build/outputs/apk/debug`:

```bash
./gradlew :composeApp:assembleDebug
```

For iOS, open the project, choose your team under Signing & Capabilities, and run. Xcode builds the Kotlin code itself.

```bash
open iosApp/iosApp.xcodeproj
```

GitHub Actions runs the tests and builds both apps on every push (`.github/workflows/build.yml`).

## Layout

```
composeApp/src/
  commonMain/  ui/    theme, navigation, components, screens
               data/  models, local store, attendance math, reminders, check-in rules, search, sync
               itu/   auth (girisv3), kepler, ninova, catalog (ITU Helper)
  commonTest/         tests and fixtures
  androidMain/        notifications, WorkManager jobs, location, Keystore storage
  iosMain/            notifications, location, Keychain
iosApp/               Xcode wrapper
```

To search another collection of notes, implement `NoteSource` (`data/Search.kt`) and add it to the list in `AppGraph`.

## How some things work

**Absence rate.** Counted in lecture hours: missed hours divided by the term's planned hours, less cancelled ones.
A term counts as at most 14 weeks, because Kepler's end date may include exam weeks. The default limit is 30%;
set each course's real limit from its syllabus.

**Location check-in.** Android runs a background job at the middle of each class. iOS doesn't allow jobs at a chosen
time, so there the app watches for arriving at and leaving the buildings of your classes, and sets the question for
the middle of the class. Both need the "always" location permission, which the app explains before asking. Android
may delay jobs to save power; if the class is over by then, nothing is asked.

**Building positions are approximate.** The coordinates in `data/Buildings.kt` are unverified estimates and may be
off by a few hundred metres. They cover the main Ayazağa teaching buildings only. Settings > Building positions sets
any building, on any campus, to where you are standing.

**Search in files.** Ninova files are found by name. PDF and text files are also found by content once they are on
the phone (downloaded, or imported). Scanned PDFs have no text to search.

**Reminders** are planned about three weeks ahead. Android renews them daily; iOS renews them when the app is opened.

## Not tested

Signing in through girisv3 and importing Ninova homework have worked for one student on Android. The rest of the ITU
import is tested only against made-up pages and responses, written from the itu-sdk documentation:

- Accounts with several student records.
- Kepler's schedule and final exams. The documentation lists field names but no sample values, so date and time formats are read leniently. Kepler's final exam page has been seen not answering at all, so it gets 25 seconds and the rest is imported without it.
- Ninova's course files and downloads. The folder icon's name is a guess carried over from itu-sdk.
- Ninova syllabus topics. itu-sdk doesn't cover them; the app looks for a table with week and topic columns on the class information page.

`iosApp/ui-test.sh` drives the iOS app on a simulator, including location check-in with a simulated position. It needs a Mac with Xcode.
Location check-in and background notifications have not been tried on real phones. ITU can change its pages at any
time, which may break importing; everything entered by hand keeps working.

## Credits

- [itu-sdk](https://github.com/AtaTrkgl/itu-sdk) by Ata Türkoğlu (MIT, [licence](licenses/itu-sdk-MIT.txt)): the sign-in flow and the Kepler and Ninova calls are ported from it to Kotlin.
- [ITU Helper](https://github.com/itu-helper) for the public course data, downloaded when you pick CRNs.
- [Manrope](https://github.com/googlefonts/manrope) typeface (SIL OFL 1.1, [licence](licenses/Manrope-OFL.txt)).

itukovan.com and notkutusu.com are deliberately not integrated. itukovan's terms forbid copying its content without
permission and its robots.txt closes its API to bots; notkutusu's robots.txt reserves rights against automated use.
