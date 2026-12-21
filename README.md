# Roomlight

Makes your phone's screen follow the light in the room, not the clock. When it gets dark, it switches to the dark theme and can slowly warm the screen.

The theme switching started as an Android port of [DarkModeBuddy](https://github.com/insidegui/DarkModeBuddy) for macOS by Guilherme Rambo.

## What it does

- **Dark theme:** goes dark when the light stays below your threshold for the length of the delay, and back when the room is clearly brighter again.
- **Warm screen:** warms the screen as slowly as you like, up to an hour. It follows the room's light, or sunset and sunrise. It goes back to normal within a minute.
- Matches the room about a second after the screen turns on. Switches while you use the phone too, unless you turn on **Don't switch while in use**.
- Waits while the phone is covered (as in a pocket), in a call, or held sideways for a game or video.
- If you change the theme or turn off Night Light yourself, it stays that way until the light in the room changes.
- Has a Quick Settings tile to turn it on and off.
- Only reads the sensor while the screen is on. Starts by itself after a reboot.

It turns off Android's own schedules for the dark theme and Night Light when it first uses them.

## Location

Only the **Sunset** choice uses it, to about 10 km. It stays on the phone.

## Updates

The app looks for a new release on GitHub when you open it, at most twice a day, and offers to install it.

## Setup

Android 10 or newer, with a light sensor.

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
- **Warmth:** the app turns on Android's Night Light and moves its warmth in small steps. Night Light starts at a light tint, which Android eases in over 3 seconds; the slow fade goes on from there. It can't get warmer than Night Light itself.

## Build

```bash
./gradlew testDebugUnitTest assembleRelease
```

## License

[BSD 2-Clause](LICENSE), same as DarkModeBuddy.
