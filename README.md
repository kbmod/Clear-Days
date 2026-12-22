# Clear Days

Clear Days is a private sobriety tracker for **Android 8.0 and later**. It works offline, requires no account, and has no internet permission.

Track each substance or habit separately. Each tracker has one sobriety date, its own reminders, and space for a personal note. You can change a date whenever you need to, without giving a reason or affecting your other trackers.

<p align="center">
  <img src="docs/screenshots/light.png" width="31%" alt="Light theme showing two trackers with separate clean times">
  <img src="docs/screenshots/dark.png" width="31%" alt="The same two trackers in dark mode">
  <img src="docs/screenshots/settings.png" width="31%" alt="Appearance settings with custom colors for the accent, background, cards, and banner">
</p>

*The screenshots use sample trackers.*

## Getting started

Install the signed Clear Days APK on your Android device, or [build the app from source](#build-from-source).

1. Tap **+ New tracker** and give it a name that feels right to you.
2. Choose your sobriety date and time. You can also pick a color and add a note under **My reason**.
3. Tap **Create tracker**. Open the tracker to see your clean time in days, hours, and minutes, along with your next milestone.

Repeat these steps for each substance or habit you want to track.

### Update a sobriety date

Open the tracker and tap **⋮ → Update sobriety date**. Select **Now** or **Choose date and time**, then tap **Update date**. Your note, color, and reminders stay the same.

If you make a mistake, tap **Undo** before leaving the tracker. Clear Days keeps only the current date. It does not save a history of previous dates.

### Set a reminder

Under **Reminders**, tap **+ Add**. Choose a daily time, specific weekdays, or a single date and time. Tap **Save reminder** and allow notifications when Android asks.

Reminders follow your phone’s local time. On Android 12 and later, you can grant **Alarms & reminders** access for more precise timing. Android may otherwise delay a reminder.

### Personalize the app

Under **Settings → Appearance**, follow your phone’s theme or choose **Light** or **Dark**.

| Interface colors | What changes |
| --- | --- |
| **Default** | White or charcoal backgrounds with blue accents |
| **Material** | Your phone’s color palette on Android 12 and later, with a blue palette on older devices |
| **Custom** | Your choice of accent, background, card, and home banner colors, saved separately for light and dark mode |

To change just one tracker, open **⋮ → Edit tracker → Choose color**. Use the RGB sliders or enter a six-digit hex color.

## Privacy and backups

Clear Days keeps your trackers in private app storage on your device. Automatic cloud backup is disabled. Notifications hide the tracker name and clean time by default. To include them, enable **Settings → Notifications → Show tracker details**.

> [!IMPORTANT]
> Uninstalling Clear Days or clearing its storage deletes your local trackers. Export a backup first if you want to keep them.

- **Settings → Privacy → Export trackers** saves an **unencrypted JSON file** containing tracker names, dates, colors, notes, and reminder schedules. Keep it somewhere private. Never attach it to a public issue.
- **Settings → Privacy → Import trackers** lets you review the number of trackers to add before confirming. It skips existing tracker IDs, so your current entries and privacy settings stay intact.

## Updating Clear Days

If you have the blue-icon app, install a newer APK signed with the same key and choose **Update**. If you use the original green-icon version 1.0.2, follow the [tracker transfer guide](TRANSFER.md) before removing it.

## Build from source

The app uses Java and native Android views. Install **JDK 21**, **Android SDK Platform 36**, and **Android SDK Build Tools 35.0.0**. Set `ANDROID_HOME` to your SDK directory. The first build needs internet access to download dependencies.

From the project root, build the debug APK, run the tests, and check Android lint.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The test suite includes Android 16 UI tests using Robolectric.

For an unsigned release APK, run `./gradlew :app:assembleRelease`. Keep signing keys and passwords outside the repository. A debug build cannot update a release installation signed with a different key.

## Font credit

Clear Days uses [Instrument Serif](https://github.com/Instrument/instrument-serif), distributed under the [SIL Open Font License 1.1](FONT-LICENSE.txt).
