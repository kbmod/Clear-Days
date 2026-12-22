# Move your trackers from Clear Days 1.0.2

Keep the old green app installed. Never clear its storage to make room for an update. Install the blue **Clear Days** app alongside it. You can keep using the green app until you have checked the new one.

## With only your phone

1. Open a tracker in the green app. Its **Since** line shows the date and time. Check the note and reminder times as well.
2. In the blue app tap **+ New tracker**, enter the same name, date and time, and add the note if you use one. Tap **Create tracker**. Recreate its reminders with **+ Add**.
3. Repeat for each tracker. Compare the dates before relying on the new app. Manual entry uses minute precision.

## Optional transfer with a trusted computer

This path copies the existing dates including seconds, notes, colors and reminders. The 1.0.2 APK in the original project is a debug build. Android's developer tool can read its local data if that same debug build is installed. This method requires your own phone and an authorized computer. Skip it if you prefer manual entry. Use one method per tracker to avoid duplicates.

1. Install [Google Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) on your computer. Turn on USB debugging in Developer options on the phone. Connect by USB and approve only your trusted computer.
2. Close the green app. Open a terminal with adb on the path. Run `adb devices` and confirm that only your phone appears with status `device`.
3. The next command makes an **unencrypted** temporary copy in the phone's Downloads folder. Use an unused filename. Do not share the file or put it in a synced folder. On macOS, Linux or Windows with adb on the path, run this as a single line, including the quotes.

```sh
adb shell "run-as app.cleardays.tracker cat no_backup/trackers.json > /sdcard/Download/clear-days-transfer.json"
```

If Android reports an error such as “package not debuggable” or “permission denied”, stop and use the phone-only steps. The old app is unchanged. Delete any empty transfer file.

4. In the blue app, open **Settings → Privacy → Import trackers**. Select **clear-days-transfer.json** from Downloads, check the count and tap **Import**. Only current sobriety dates are used. Existing trackers with matching IDs are skipped.
5. Check your dates, notes and reminders, then delete the temporary JSON from Downloads and empty its trash. Turn off USB debugging. You can revoke USB debugging authorizations in Developer options.

## After either method

Allow notifications in the blue app if you use reminders. Check the reminder times and Android alarm access. To avoid duplicate notifications, turn off notifications for the green app in Android settings once the blue app is working. Keep a private backup using **Settings → Privacy → Export trackers** in the blue app.
