# Privacy

Zaman stores sessions, drafts, subjects, goals, settings, and timer state in the app’s private storage on your Android device. It works without an account and has no internet permission, advertising, or analytics. The GitHub link in Settings opens your chosen browser. Visiting the link sends a request from that browser to GitHub.

## Files and backups

Zaman can keep a GIF clock background and an optional looping study-audio file imported through Android's file picker. Both stay in app-private storage. A portable backup can include the clock GIF. The study-audio file stays on the device and can be selected again after moving to a new phone.

When you choose a clock photo or an alert sound, Zaman copies it into private storage. Android’s file picker gives the app access to the file you choose. For an imported notification sound, Zaman grants Android’s notification player read access to the private copy so it can play the alert.

**Settings → Backup & Data → Save Backup** saves a JSON file to the location you select. It includes saved sessions, subjects, goals, presets, preferences, and supported custom media. The file is unencrypted. If you choose a cloud-backed file provider in the picker, that provider handles the upload under its own settings. Anyone with access to the file can read it. Active timers and drafts are excluded. Zaman opts out of Android’s automatic backup.

**Restore Backup** previews the file before you confirm replacement of your study data. Restoring resets the active timer and clears drafts.

## Notifications and alarms

On Android 13 and later, notification permission lets Zaman display timer controls and completion alerts. Their visibility on the lock screen follows your Android notification settings. Android’s exact alarm access lets timed sessions finish on schedule in the background. With that access off, Android may deliver the alarm later. After a reboot the app checks whether it needs to reschedule a timer.

The DND button opens Android’s Do Not Disturb settings. If you’ve already given Zaman access, you can use it to silence interruptions during focus. Zaman removes its own rule when you pause, take a break or finish.

## Deletion

You can delete individual sessions and subjects or discard drafts. **Erase Study Data** clears study records and subject goals and stops the timer. It keeps your daily target, timer presets, appearance, and imported media. To remove all private app data, use Android’s **Clear storage** or uninstall Zaman. Delete exported backup files separately wherever you saved them.
