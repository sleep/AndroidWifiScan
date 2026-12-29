# Wifi Scan

Find the spot in your home where Wi-Fi works best. Android 8.0 or later.

| Live | Spots | Networks | Tools | Ping |
|---|---|---|---|---|
| ![Live signal reading and one-minute chart](docs/live.png) | ![Places ranked by signal](docs/spots.png) | ![Nearby networks and channel chart](docs/networks.png) | ![List of network tools](docs/tools.png) | ![Ping results](docs/ping.png) |

<sub>Emulator screenshots. The spots are sample data.</sub>

## Install

You need JDK 17 or later, Android SDK 36, and a phone with USB debugging on.

1. Point `ANDROID_HOME` at your Android SDK.
2. Plug in the phone.
3. In this folder, run:

```sh
./gradlew installDebug
```

## Find your best spot

1. Join the Wi-Fi network you want to test and open **Live**.
2. Walk somewhere and stand still for 10 seconds.
3. Tap **Measure this spot**. It takes 15 seconds.
4. Repeat in other places.
5. Open **Spots**. The best place is at the top.

**Moving the router instead?** Stay where you need Wi-Fi, move the router, and measure after each move.

**Adding a repeater?** Put it where signal is still -60 to -67 dBm. In a dead zone it only repeats a bad signal.

## Read the number

Closer to zero is better.

| dBm | Rating | What to expect |
|---|---|---|
| -50 or better | Excellent | Full speed for anything |
| -51 to -60 | Good | 4K and gaming |
| -61 to -67 | Fair | Video calls |
| -68 to -75 | Weak | Browsing works, calls may stutter |
| -76 or worse | Poor | Dropouts |

## What each tab does

- **Live**: signal now, the last minute, and router replies five times a second. The number flashes on each new reading. Tap the speaker for a beep that is higher when signal is stronger.
- **Spots**: your measured places, ranked by average signal.
- **Networks**: nearby networks, and the quietest 2.4 GHz channel for your router.
- **Tools**: speed test, ping, device finder, trace route, port check, DNS lookup, connection details.

## If something looks wrong

- **The number is slow to change.** Android refreshes signal only about every 3 seconds. Apps cannot speed that up.
- **No network name, or no nearby networks.** Allow precise location and switch location on. Android requires both.
- **"Showing earlier results" on Networks.** Android allows 4 scans every 2 minutes. Wait, or turn off "Wi-Fi scan throttling" in Developer options.
- **"No replies" from the router.** Some routers ignore pings. The signal reading still works.

## Privacy

No accounts, ads or tracking. Spots stay on the phone.

The app contacts the internet only when you use a tool. The speed test uses `speed.cloudflare.com` and can use up to 800 MB. It and the default ping and trace target use Cloudflare's `1.1.1.1`.

## Develop

```sh
./gradlew testDebugUnitTest lintDebug
```

The bundled Barlow typeface is under the SIL Open Font License: see [`licenses/`](licenses/Barlow-OFL.txt).
