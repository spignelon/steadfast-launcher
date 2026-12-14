# Safe web

An optional extra that hides adult websites on the whole phone, in every browser and app, and is slow to turn off. It is separate
from the app guard and from bedtime: switch it on in **Settings > Stay on track > Safe web**, or in the last step of setup.

## What it does

Every app starts a visit to a site by asking the phone's DNS for the site's address. Safe web answers "no such site" for the adult
sites on a list. The list is **not part of the app**: when you set up the filter on this phone, Steadfast downloads the open
[StevenBlack/hosts](https://github.com/StevenBlack/hosts) "porn only" list from GitHub (about 2 MB, `raw.githubusercontent.com` only, over
https), turns it into a small hashed list on the phone (about 47,000 names) and refreshes it about once a week. It does not see pages,
searches, messages or what you type, and the only thing it ever downloads is that list.

Two levels, chosen at setup:

- **Family-friendly**: the list, plus Google, Bing and DuckDuckGo kept on safe search and YouTube kept on Restricted mode (the
  look-ups for those sites are pointed at the addresses the services publish for this: `forcesafesearch.google.com`,
  `restrict.youtube.com`, `strict.bing.com`, `safe.duckduckgo.com`).
- **Adult sites only**: just the list. Searching and YouTube are left alone.

## Three ways to run it

| | Filter on this phone | Private DNS | Strict (adb) |
|---|---|---|---|
| What | A DNS-only VPN built into Steadfast | Android's Private DNS set to a family DNS provider | Steadfast as device owner, plus either of the two |
| Needs | Allow the VPN once | Android 9+, set the host by hand (or with the adb grant) | A computer with adb, a phone with no accounts |
| Another VPN | Can't run at the same time (Android has one VPN slot) | Can | Can with Private DNS |
| Hosts | n/a | `family.adguard-dns.com` (Family-friendly), `family.cloudflare-dns.com` (Adult sites only) | |

### Filter on this phone

Not a real VPN. The system is told its DNS server is a made-up address (`192.0.2.2` and an IPv6 twin); the addresses of well-known
public resolvers are also sent into the tunnel, so an app that talks to `8.8.8.8` directly is filtered too. Nothing else is routed, so
all other traffic leaves the phone as usual. A question is filtered, then answered from the phone's own DNS servers over the real network
(the sockets are protected from the VPN). TCP and other UDP sent into the tunnel are refused at once, which makes DNS-over-HTTPS/TLS
fail fast so the phone falls back to the filtered path. Names of public DoH/DoT providers and Firefox's canary name get "no such
site" for the same reason.

### Private DNS

For people who need their own VPN. Steadfast shows the host, opens Network settings, and checks Android's Private DNS setting live.
Safe web switches on when it sees the right host. The lookups then go to that provider, who applies its own list.

### Strict

Two optional adb commands, shown in the app with a Copy button:

```
adb shell pm grant <package> android.permission.WRITE_SECURE_SETTINGS
adb shell dpm set-device-owner <package>/app.steadfast.launcher.safeweb.SafeWebAdminReceiver
```

The first is **Self-healing**: Steadfast can set Private DNS itself and switches its accessibility permission back on if it is turned
off. The second is **Strict**: Android itself refuses changing Private DNS or VPN settings, uninstalling Steadfast, safe mode,
adding users, factory reset from Settings, the date and time and (release builds) USB debugging; Chrome is told to force SafeSearch
and Restricted YouTube and to keep its own secure DNS and incognito off; and Steadfast is pinned as the home app. Android only
allows the second command on a phone with no accounts: remove them first and add them back afterwards.

## Turning it off takes 7 days

Anything that makes Safe web weaker is a request: it waits 7 days, then you confirm. You can cancel any time, and asking again does
not restart the clock. Weaker means: off, Family-friendly to Adult sites only, filter to Private DNS, leaving Strict. Making it
stricter is instant. The waits follow the same clock rules as the rest of Steadfast (within one boot only the monotonic clock counts).

A restore of a backup can only keep or add Safe web: a copy already on is never weakened, requests from the backup are dropped, and
Strict can't be set by a file.

## When it stops working

If Safe web is switched on but not working (the filter is not running because another VPN took over, or Private DNS is not set to
the right host) for more than about 20 seconds, Steadfast closes everything except the phone, messages, contacts and the clock
(Settings and Steadfast stay open so you can fix it), and the home screen turns into a short list with a **Fix it** button.
Not knowing (no network) is never counted as down. The accessibility permission is needed to close other apps; without it only
Steadfast's own home screen changes.

## Honest limits

- It hides sites **by name**. Sites that are not in the list, and anything reached by an address or an app with its own built-in
  resolver on an address Steadfast doesn't know, are not covered.
- Standard mode can be undone by safe mode, another home app, a factory reset or uninstalling. Strict closes the first three and
  uninstalling; a factory reset from recovery remains.
- Lookups the filter lets through go to your network's usual DNS server, unencrypted, exactly as they did before.
- A picture-in-picture or already open page of a blocked site isn't closed; the next lookup fails.
- A web app shortcut from a browser follows the same rules as the browser.
- The list needs a first download, so the filter can't be set up offline (Private DNS can). If a weekly refresh fails the old list stays;
  a refresh that is too small or less than half the size of the current one is refused. If the list is ever missing the filter doesn't
  start and Safe web counts as not working (apps other than the essentials stay closed) until it has been downloaded again.
- Whoever runs the list's source could change what it blocks. The app only ever uses it to hide sites (never to allow one), a built-in set of
  big shared platforms is never blocked as a whole, and the size check above stops a sudden wipe or flood.

## Code map

- `safeweb/Blocklist.kt` (download, check, store, weekly refresh), `safeweb/dns/HostsParser.kt` (hosts file to hashed list), `safeweb/dns/`: `DomainFilter` (hashed list), `DnsFilter` (decides block / rewrite / forward, using dnsjava), `SafeSearchMap`, `DohGuard`,
  `IpPacket`, `PacketRouter`, `DnsResponder` (pure, tested on the JVM).
- `safeweb/`: `SafeWebVpnService`, `DnsTunnel` (poll loop), `UpstreamClient`, `NetworkTracker`, `SafeWebMonitor` (is it down?),
  `SafeWebController`, `SafeWebStrict`, `PrivateDnsCheck`.
- `data/SafeWebPolicy.kt` (the 7-day rule, strength, down gate), `guard/GuardPolicy.rules(... safeWebDown)`,
  `ui/settings/SafeWebPage.kt`, `ui/home/Bedtime.kt` (`SafeWebDownScreen`).
- Credits and licences: `THIRD_PARTY_NOTICES.md`.
