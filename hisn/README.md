# حِصن (Hisn)

An Android app that blocks adult sites for its own user, in every browser and app, and makes the
decision to turn blocking off a slow one. Android 8 or later. Arabic interface.

## How it works

- `HisnVpnService` runs a VPN that stays on the phone and receives only DNS queries. Other traffic
  is not routed through it.
- `DomainFilter` answers "no such site" for the bundled list (47,000+ domains with all their
  subdomains), adult TLDs, a few keywords, the user's own additions, and encrypted-DNS servers that
  would bypass the filter. It forces safe search on Google, Bing, DuckDuckGo and Yandex.
- Everything else is resolved by Cloudflare's family resolver (1.1.1.3), then by the network's own
  DNS server if that one does not answer.
- `OffTimer` enforces the wait (1 hour to 1 week, 24 hours by default) before blocking can be
  turned off. It ignores the phone's clock. After the wait there is a one-hour window.

## Limits

- It filters by site name, so it cannot hide adult content inside an app or site that is otherwise
  allowed (X, Reddit, Telegram). Those sites can be blocked whole from the app.
- Another VPN, or removing this one in Android's settings, stops it. A notification says so.
- "Block connections without VPN" must stay off, because most traffic does not enter this VPN.
- Private DNS must be "Automatic" or "Off", not a named provider.

## Build

    ./gradlew testReleaseUnitTest assembleRelease

The APK is written to `app/build/outputs/apk/release/`. `app/sideload.keystore` is a throwaway key
kept here so that new builds install over old ones; use a private key for any public release.

Refresh the domain list with `python3 tools/update_blocklist.py`. It comes from
[StevenBlack/hosts](https://github.com/StevenBlack/hosts) (MIT) and the sources merged there.
