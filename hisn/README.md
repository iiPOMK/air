# حِصن (Hisn)

An Android app that blocks adult sites for its own user, in every browser and app, and makes the
decision to turn blocking off a slow one. Android 8 or later. Arabic interface.

## How it works

- `HisnVpnService` runs a VPN that stays on the phone and receives only DNS queries. Other traffic
  is not routed through it.
- From Android 9 on no VPN is used (government and bank apps refuse to run beside one): the person
  sets Android's Private DNS to `adult-filter-dns.cleanbrowsing.org` (`PrivateDns`), and
  `GuardService` reads the browser's address bar, on the phone, to close a listed site and remind.
  The sites added by hand are then blocked in browsers only. `HisnVpnService` remains for Android 8
  and for phones that have not switched yet.
- `DomainFilter` answers "no such site" for the bundled list (47,000+ domains with all their
  subdomains), adult TLDs, a few keywords, the user's own additions, and encrypted-DNS servers that
  would bypass the filter. It forces safe search on Google, Bing, DuckDuckGo and Yandex,
  and blocks search engines where that is not possible.
- Everything else is resolved by Cloudflare's family resolver (1.1.1.3), then by the network's own
  DNS server if that one does not answer.
- `GuardService` (an accessibility service) closes a browser in which an adult site was opened and
  covers the screen with a reminder: one of six views, a verse and the user's own reason. When any
  other app looks such a site up (a feed preloads links, a page loads adverts) it is only blocked,
  because nobody chose to open it.
- `ScreenScanner` and `ImageJudge` look at the open app every 3 seconds (Android 11 or later). Two
  models must both be sure, three looks in a row, before anything happens. Feeds such as Instagram
  get a 5-second reminder and are closed only at the third picture within 10 minutes. The models
  run on the phone; screenshots are not stored or sent.
- The lock is chosen by the user. While it is on, `GuardService` leaves the settings pages about
  Hisn (uninstall, force stop, accessibility, device admin, VPN), custom private DNS, other users
  and developer options, closes known bypass apps, and restarts the VPN if something stopped it.
- `OffTimer` enforces the wait (1 to 30 days, 3 by default) before blocking can be turned off. It
  ignores the phone's clock, and opening an adult site restarts it. After the wait there is a
  one-hour window in which five sentences must be typed by hand.
- `Streak` counts days since protection began and the fortress level; "resisted" counts reminders
  that were read to the end.

## Limits

- Site names cannot reveal adult content inside an allowed site or app; only the picture check can.
- The picture models make mistakes in both directions. On 1762 ordinary photos of people (COCO
  val2017, cropped like a phone screen) they wrongly flagged about 0.9% in a single look; version 2
  flagged 16%. How many indecent pictures they miss has not been measured.
- No ordinary app can be impossible to remove. Safe mode, a computer with adb, or a factory reset
  still get around the lock.
- "Block connections without VPN" must stay off, because most traffic does not enter this VPN.
- Private DNS must be "Automatic" or "Off", not a named provider.

## Build

    ./gradlew testReleaseUnitTest assembleRelease

The APK is written to `app/build/outputs/apk/release/`, signed with `app/sideload.keystore`, a key
that was public. Releases are signed again with a private key: `tools/sign.sh` (Android 9 or later
then accepts only that key). Add `-Pemulator` for an x86_64 build.

`app/src/test/.../PreviewTest.java` draws every screen into `app/build/previews/`.

`site/` is the download page. Put the signed APK in it as `hisn.apk` before publishing. It holds the
iPhone part as well: a DNS profile (`hisn.mobileconfig`) and a small web app with the fortress and
the reminder. iOS lets neither watch the screen nor close apps.
Refresh the domain list with `python3 tools/update_blocklist.py`. It comes from
[StevenBlack/hosts](https://github.com/StevenBlack/hosts) (MIT) and the sources merged there.

`app/src/main/assets/nsfw.tflite` is MobileNetV2Mid from [NSFWJS](https://github.com/infinitered/nsfwjs)
4.3.0 (MIT), converted with `tools/model/unpack.js` and `tools/model/convert.py` (TensorFlow 2.15). `nsfw2.tflite` is its
MobileNetV2 model, converted with the `_layers` scripts beside them. Verses come from quran-json 3.1.2
(`tools/verses.js`). The fonts are Alexandria and Amiri Quran (OFL, see `licenses/`).
