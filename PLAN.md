# Prayer Counter: build plan

An offline Android app, for personal use and shared with friends and family as an APK. It does two jobs well:

1. **Counts rak'ahs while you pray.** Phone sits in front of your sujood spot and counts sajdas and rak'ahs by itself.
2. **Tracks your prayers.** Log the five daily prayers, keep a streak, and work down the prayers you owe (qada).

The link between them: finish a counted prayer, tap once, and it's logged.

Reference: [Haqibat Almomen](https://apps.apple.com/us/app/id935681991?l=ar). Its listing describes the same phone-at-sujood counter, but no missed-prayer tracker. We copy the idea, not its design, name, text or assets.

## Scope

**In v1:** rak'ah counter, daily log, streak, qada tracker, prayer times, reminders, Arabic and English, backup file.

**Not in v1:** Quran, duas, qibla, adhan audio, accounts, cloud sync, ads, fasting qada, widget. The widget is the first candidate for v1.1.

## Screens

| Screen | What it does |
|---|---|
| **Today** (home) | Day circle: five prayers around a ring, countdown to the next one in the middle. Below it, prayers owed and "Start counter". |
| **Counter** | Pick a prayer, place the phone, pray. Huge rak'ah number, small sajda indicator, nothing else. |
| **Qada** | Amount owed per prayer, "made one up" buttons, daily goal, estimated finish date. |
| **History** | Month calendar. Tap any day to fix it. |
| **Settings** | Location, calculation method, reminders, language, sensor test, backup. |

First launch: language, location, calculation method (no default, so it must be picked), then "do you owe prayers already?" (skippable).

**Look:** traditional Islamic. Deep green and gold, geometric patterns on headers and cards, drawn by us so there's no borrowed art. The counter screen drops the patterns: near-black with a gold number, so nothing distracts you.

**Day circle details**

- Prayers run clockwise: Fajr left, Dhuhr top, Asr right, Maghrib lower right, Isha lower left. Same order in Arabic, like a clock face.
- Each prayer shows its name, time, status and streak. The ring fills as the day passes.
- Tap targets are at least 56dp, and the label counts as part of the target. Tap to log on time; hold for the other statuses. Undo either way.
- Status uses a shape as well as a colour, so it's readable if you're colour-blind. Screen readers get the prayers as a plain ordered list.
- On small screens or with very large text, it falls back to a simple list.

**Digits** follow the app language (٣ in Arabic, 3 in English), with a switch in Settings.

## 1. Rak'ah counter

**Detection:** in sujood your head covers the proximity sensor; when you rise it clears.

```
CLEAR --covered 0.5s--> SAJDA --clear 0.7s--> CLEAR   (+1 sajda)
2 sajdas = 1 rak'ah completed
```

- A sajda counts when you rise, so the number never changes while you're still down.
- The delays stop a hand passing over, or a small head shift, from counting as an extra sajda. The numbers are starting guesses, to be tuned on a real phone.
- The screen shows the rak'ah you are **in**, so it moves to 2 after the second sajda of rak'ah 1. After the last sajda it shows "final" instead of a number that doesn't exist.
- Rak'ah targets: 2/4/4/3/4, with a travel switch that makes the 4s into 2s.
- The screen stays on and dim. No sound. One short vibration when you enter the final rak'ah, and nothing before that.
- Tapping −1 or +1 sajda corrects a miscount.
- At the end, one tap confirms and logs the prayer. It never logs by itself, in case the sensor miscounted.

**Main risk:** proximity sensors differ a lot. Some only see a few centimetres, and some phones fake the sensor in software. So:

1. Proximity sensor first.
2. Light sensor if proximity is missing or unreliable, calibrated when the prayer starts. Weak in dark rooms.
3. Tap anywhere on the screen as the last resort.

On many Xiaomi, Redmi and Poco phones the proximity sensor is [software that uses the speaker and microphone](https://www.businesswire.com/news/home/20240116768270/en/Elliptic-Labs-Shipping-on-Xiaomi-POCO-X6-Pro-Smartphone), and it may not respond the same way when the phone is lying on a mat. Those are our main phones, so light and tap modes get built in step 1, not bolted on later.

A 10-second **sensor test** picks the mode and shows where to place the phone. No camera, ever.

## 2. Daily log and streak

- Status is one of: **on time**, **made up late**, **missed**, **exempt**, or not logged yet.
- **Unlogged becomes missed** once the prayer's time ends, and goes onto what you owe. Counting starts from the first prayer after setup, never earlier.
- These are marked "added automatically". After time away, Today shows "12 prayers were added as missed" with a quick way to fix them all at once.
- After more than 30 days away, the app asks what happened instead of adding hundreds of misses.
- **Exempt mode** in Settings marks passing prayers exempt instead of missed.
- The app catches up whenever it opens, so this doesn't depend on a background job. Running it twice never adds a prayer twice.
- "Missed" adds one to qada. Changing it back removes that one.
- A day starts at Fajr, so Isha prayed after 12 am counts for the right day.
- **Five separate streaks**, one per prayer: days in a row that prayer was on time. Missing Fajr only resets Fajr. Exempt days pause a streak without breaking it.
- Fixing a wrongly missed prayer restores its streak, because streaks are always worked out from the log.

## 3. Qada tracker

- **Starting amount:** enter totals per prayer, or estimate from years/months/days, minus any exempt days. Always editable, and labelled as an estimate.
- **Owed** = starting amount + missed − made up, kept per prayer.
- Prayers missed while travelling stay marked as shortened, so you know to make up 2 rak'ahs.
- "Make up now" opens the counter with the right rak'ah count, then takes one off.
- **Finish date** comes from your average over the last 30 days. Hidden until there are 7 days of data.
- Undo on every action, because mis-taps on this number feel bad.

## 4. Prayer times and reminders

- Calculated on the phone with [Adhan](https://github.com/batoulapps/adhan-kotlin) (`adhan2:0.0.7`).
- **No default method.** The user picks Jafari or one of Adhan's built-in methods at first launch, and can change it in Settings. A change applies from then on and never rewrites past days.
- Adhan has no Jafari preset, and its Maghrib is plain sunset. We add a thin wrapper with Fajr 16°, Maghrib 4°, Isha 14°. Automated tests compare five methods in two cities, summer and winter, with [Aladhan](https://aladhan.com/prayer-times-api), a separate calculator; all are within 2 minutes. Still worth checking against your local timetable.
- Far north, where twilight or even night can disappear, times use the angle-based rule and the nearest latitude with a normal day.
- When each prayer's time ends (used to mark a prayer missed): Fajr at sunrise, Dhuhr and Asr at sunset, Maghrib and Isha at religious midnight. Non-Jafari methods: Dhuhr ends at Asr, Maghrib at Isha, and Isha at Fajr. Asr can be logged from Dhuhr, and Isha from Maghrib, for people who combine them. Get them checked by someone qualified.
- Location: approximate, read once, or typed in by city. Stored only on the phone.
- Two optional reminders: when a prayer starts, and before it ends if still unlogged. Setup offers both; they're off until chosen.
- Android 14+ [denies exact alarms by default](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms). Ask only when reminders are turned on; if refused, use approximate alarms. Reschedule after reboot, time change or timezone change.

## 5. Export and import

**Export**
- One versioned JSON file holding the log, qada and settings. Save it or share it through Android's normal menus.
- Saved location is left out, since these files get sent around. The app asks for it again after an import.
- The file isn't encrypted, and the export screen says so.

**Automatic backup**
- Pick a folder once; the app saves a copy there weekly and keeps the last 4.
- Settings shows the date of the last good backup. If the folder disappears or a save fails, the app says so.
- A folder on the phone doesn't help if the phone is lost, so the app suggests sharing a copy somewhere else now and then.

**Import replaces everything**
1. Check the file fully first. A damaged file, or one from a newer app version, changes nothing.
2. Show both sides: "Phone: 210 days, 142 owed. Backup: 180 days, 150 owed."
3. Save a safety copy of what's on the phone, then replace it all in one go. If anything fails, the old data stays.
4. Offer "undo import", which restores the safety copy.
5. Days between the backup and today are **not** marked missed automatically. The app shows them and asks, otherwise an old backup would add weeks of fake debt.

## Phone support

- **Android 8 and up, phones only.** It opens on tablets and foldables but isn't designed for them.
- **Main phones:** Xiaomi/Redmi/Poco first, then Oppo and Huawei. No iPhone version.
- **No Google Play Services needed**, since newer Huawei phones don't have them. Location uses Android's own API, with typing a city as the fallback.
- **These brands can stop background apps.** When reminders are turned on, the app shows short steps for that brand, such as [autostart on Xiaomi](https://dontkillmyapp.com/xiaomi) and no battery restrictions, plus a "test reminder in 1 minute" button.
- **Nothing important depends on the background.** Missed prayers are worked out when the app opens, and an overdue weekly backup runs then too. At worst, a reminder comes late.

## Technical design

- Kotlin, Jetpack Compose (Material 3), Room for data. Settings use Android's built-in SharedPreferences and weekly backups its JobScheduler, so there are fewer libraries to keep up to date.
- minSdk 26, targetSdk 36 (also [Play's minimum for new apps](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en), if it ever goes public).
- One Gradle module, no dependency-injection framework. The app is too small to need more.
- No internet permission, which makes "your data stays on your phone" provable.

```
domain/    pure Kotlin, no Android: SajdaDetector, StreakCalculator,
           QadaLedger, PrayerTimesProvider
data/      Room, settings, backup, cities, location
sensor/    proximity, light and tap inputs feeding SajdaDetector
reminders/ alarms, notifications, boot receiver
ui/        today, counter, qada, history, settings, onboarding
```

Two tables:

| Table | Columns |
|---|---|
| `prayer_log` | day + prayer (key), status, automatic, shortened, logged_at |
| `qada_entry` | id, prayer, change (+/−), reason (starting / missed / made up / correction), source_day, shortened, created_at |

Owed is always the sum of `qada_entry`, never a separately stored number, so the two can't drift apart.

## Builds and downloads

- **GitHub Actions** runs the tests and builds an APK on every push. If tests fail, no APK.
- **Test builds** install as a separate app, "Prayer Counter Dev", so they never touch your real prayer data. They're signed with a throwaway key kept in the repo.
- **Real versions** come from a version tag (like `v1.0.0`) and land on the GitHub Releases page, ready to download on a phone.
- **The real signing key stays out of the repo**, in GitHub's encrypted secrets, with a copy kept somewhere safe by the owner. Android only accepts updates signed with the same key, so losing it means everyone has to uninstall and reinstall.
- No update check inside the app, since it has no internet permission. Friends get new versions from the Releases page.

## Status

| # | Step | State |
|---|---|---|
| 1 | Counter | Built. Works with simulated sensors. **Still needs 10 real prayers counted correctly on a Xiaomi phone.** |
| 2 | Log and streaks | Built and tested |
| 3 | Qada | Built and tested |
| 4 | Times and reminders | Built and tested. Needs an overnight check on a Xiaomi and an Oppo or Huawei. |
| 5 | Arabic, dark mode, export and import | Built and tested. Arabic wording needs a read-through by a native speaker. |
| 6 | Release | Workflow ready. Needs the owner's signing key. |

## Testing

- **Automated:** detector fed with recorded sensor traces (normal, fast, fidgety, hand passing over); automatic misses, streak and ledger edge cases (a week away, after midnight, exempt, travel, edits); prayer times against a timetable; backup round trip, damaged and newer-version files, an import that fails halfway, importing an old backup.
- **On GitHub:** every push also runs the APK on Android 8 and Android 16 emulators, moves the simulated proximity sensor, and presses 800 random buttons.
- **By hand:** counter accuracy on real phones, and reminders left overnight on a Xiaomi and one Oppo or Huawei. An emulator can't tell us this.

## Decisions

- Calculation method is picked at first launch.
- For friends and family: no Play Store work in v1.
- One streak per prayer. Made-up prayers clear debt but don't rescue a streak.
- Unlogged prayers count as missed automatically.
- Counter vibrates once, entering the final rak'ah. Logging takes one tap to confirm.
- Old debt can be typed in exactly or estimated.
- Green and gold traditional look, with a day circle as home.
- Digits follow the language, with a switch.
- Backup file plus weekly automatic copies. Importing replaces everything.
- Kotlin and Compose. Arabic and English from day one, no other languages in v1.
- Claude writes the code, the owner tests each build on a phone. Each build comes with a short list of what to try.
