# Roomlight

Switches your phone to the dark theme and slowly warms the screen, by the light in the room, by sunset, or at hours you pick.

The theme switching started as an Android port of [DarkModeBuddy](https://github.com/insidegui/DarkModeBuddy) for macOS by Guilherme Rambo.

## What it does

- **Dark theme** and **Warm screen** are separate. Each can follow the **Room light**, **Sunset** (to sunrise) or your own **Hours**.
- **Room light:** goes dark when the light stays below your threshold for the length of the delay, and back when it's clearly brighter again.
- **Always at night:** with **Room light**, it can also stay dark or warm from sunset or during your hours, even in a bright room.
- **Warm screen:** you pick how warm, and how slowly it fades in, up to an hour. The screen shows the warmth while you drag the slider.
- If you change the theme or turn off Night Light yourself, it stays that way until the next change.
- Has a Quick Settings tile to turn it all on and off. Starts by itself after a reboot.
- Only works while the screen is on, and only reads the light sensor if something follows the room.

More to adjust:

- **Room light:** how dark and how bright it has to get, a delay for each, whether to skip the delay when the screen turns on, and whether to ignore the sensor in a pocket.
- **Don't change:** while you use the phone (then it only changes just after the screen turns on), during calls, or while held sideways, as for games and video.

It turns off Android's own schedules for the dark theme and Night Light when it first uses them.

## Location

Only the **Sunset** choice uses it, to about 10 km. It stays on the phone.

## Updates

The app looks for a new release on GitHub when you open it, at most twice a day, and offers to install it.

## Setup

Android 10 or newer. **Room light** needs a light sensor.

Android doesn't let apps change these settings, so this needs one command from a computer, once per install:

1. On the phone, turn on USB debugging in Developer options, and connect it.
2. Install the app from the [latest release](https://github.com/vibribbonee/roomlight-android/releases/latest).
3. Allow it to change the settings:

```bash
adb shell pm grant dev.vibribbonee.roomlight android.permission.WRITE_SECURE_SETTINGS
```

You can turn USB debugging off afterwards. If your phone keeps stopping the app, tap **Allow in background** in it.

## How it works

- **Theme:** the app writes Android's `ui_night_mode` setting. The system only reads that again when car mode ends, so the app turns car mode on and straight off. If car mode is really on, it waits. Apps that react to car mode, such as automation apps, may notice this.
- **Warmth:** the app turns on Android's Night Light and moves its warmth in small steps. Android only shows a new warmth when it works the screen's colours out again, so the app also rewrites the colour correction setting with the value it already had. Night Light starts at a light tint, which Android eases in over 3 seconds; the slow fade goes on from there. It can't get warmer than Night Light itself.

## Build

```bash
./gradlew testDebugUnitTest assembleRelease
```

## License

[BSD 2-Clause](LICENSE), same as DarkModeBuddy.
