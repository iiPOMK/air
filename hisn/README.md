# حِصن (Hisn)

An Android app that blocks adult sites for its own user, in every browser and app, and makes the
decision to turn blocking off a slow one. Android 8 or later. Arabic interface.

## How it works

- `HisnVpnService` runs a VPN that stays on the phone and receives only DNS queries. Other traffic
  is not routed through it.
- `DomainFilter` answers "no such site" for the bundled list (47,000+ domains with all their
  subdomains), adult TLDs, a few keywords, the user's own additions, and encrypted-DNS servers that
  would bypass the filter. It forces safe search on Google, Bing, DuckDuckGo and Yandex,
  and blocks search engines where that is not possible.
- Everything else is resolved by Cloudflare's family resolver (1.1.1.3), then by the network's own
  DNS server if that one does not answer.
- `GuardService` (an accessibility service) closes the app in which an adult site was opened and
  covers the screen with a reminder: a mosque at night, a verse and the user's own reason. Advert
  networks are blocked without a reminder, because ordinary sites load them too.
- `ScreenScanner` and `ImageJudge` look at the open app every 3 seconds (Android 11 or later) and do
  the same for indecent pictures. The model runs on the phone; screenshots are not stored or sent.
  Two looks in a row must agree.
- The lock is chosen by the user. While it is on, `GuardService` leaves the settings pages about
  Hisn (uninstall, force stop, accessibility, device admin, VPN) and custom private DNS.
- `OffTimer` enforces the wait (1 to 30 days, 3 by default) before blocking can be turned off. It
  ignores the phone's clock, and opening an adult site restarts it. After the wait there is a
  one-hour window in which five sentences must be typed by hand.
- `Streak` counts days since protection began and the fortress level; "resisted" counts reminders
  that were read to the end.

## Limits

- Site names cannot reveal adult content inside an allowed site or app; only the picture check can.
- The picture model makes mistakes in both directions. Its authors report about 90-93% accuracy.
- No ordinary app can be impossible to remove. Safe mode, a computer with adb, or a factory reset
  still get around the lock.
- "Block connections without VPN" must stay off, because most traffic does not enter this VPN.
- Private DNS must be "Automatic" or "Off", not a named provider.

## Build

    ./gradlew testReleaseUnitTest assembleRelease

The APK is written to `app/build/outputs/apk/release/`. `app/sideload.keystore` is a throwaway key
kept here so that new builds install over old ones; use a private key for any public release.

Refresh the domain list with `python3 tools/update_blocklist.py`. It comes from
[StevenBlack/hosts](https://github.com/StevenBlack/hosts) (MIT) and the sources merged there.

`app/src/main/assets/nsfw.tflite` is MobileNetV2Mid from [NSFWJS](https://github.com/infinitered/nsfwjs)
4.3.0 (MIT), converted with `tools/model/unpack.js` and `tools/model/convert.py` (TensorFlow 2.15).
