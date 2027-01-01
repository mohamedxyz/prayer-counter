# Prayer Counter

An offline Android app that counts your rak'ahs while you pray, and keeps track of the prayers you've prayed, missed and still owe.

![Home, counter, qada and history screens](docs/screens.png)

- **Rak'ah counter:** lay the phone in front of your sujood spot. It counts with the proximity sensor, the light sensor, or a tap, whichever works on your phone.
- **Daily log:** one tap per prayer, with a separate streak for each.
- **Qada:** unlogged prayers are added automatically, and you work the total down.
- **Private:** the app has no internet permission. Your data leaves the phone only if you share a backup.
- Arabic and English, Android 8 and up.

## Install

Download the APK from [Releases](../../releases) and open it on your phone. "Test build" is the newest work in progress; it installs separately as *Prayer Counter Dev* and never touches your real data.

On Xiaomi, Oppo and Huawei phones, follow the battery steps in Settings → Reminders, or the phone may block reminders.

If the count is wrong, run the sensor test again (Settings → Detection). If it's still wrong, use "Share last sensor reading" and include it in a bug report.

## Build

Needs JDK 17 or newer and the Android SDK.

```
./gradlew testDebugUnitTest lintDebug assembleDebug
```

[PLAN.md](PLAN.md) explains how it works and why.

## Release

One-time setup: create a signing key and add two secrets under Settings → Secrets and variables → Actions.

```
keytool -genkeypair -keystore release.keystore -alias prayer-counter \
  -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=Prayer Counter"
base64 -w0 release.keystore
```

| Secret | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | the base64 text |
| `RELEASE_KEYSTORE_PASSWORD` | the password you chose |

Keep the key and password somewhere safe, outside this repository. Without them nobody can update an installed app.

For each release, raise `appVersionName` and `appVersionCode` in `gradle.properties`, then run the **Release** workflow from the Actions tab.

## Credits

Prayer times: [Adhan](https://github.com/batoulapps/adhan-kotlin) (MIT). City list: [GeoNames](https://www.geonames.org) (CC BY 4.0). Font: [Amiri](https://github.com/aliftype/amiri) (SIL Open Font License).
