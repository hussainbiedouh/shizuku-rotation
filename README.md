# Shizuku Rotation

Flutter Android app + Quick Settings tile that unlocks reverse-portrait (180°) auto-rotation on phones whose ROM only rotates between 0° and 90°/270°.

## Features

- **QS tile "Rotation"** cycles three modes with a tap:
  - **Portrait** – rotation locked (0°).
  - **Rotate** – stock Android auto-rotate.
  - **Full-rotate** – auto-rotate in all four orientations, including upside-down (180°), using a foreground service that writes `user_rotation` from the orientation sensor.
- **App UI** – a single permission button (turns into a green check once granted) and a Full-rotate toggle.
- **Minimal grants** – only `WRITE_SETTINGS` ("Modify system settings") is needed. If Shizuku is running, setup grants it automatically via `appops set <package> android:write_settings allow`; otherwise the button opens the system toggle page. Shizuku is only used for this one-time grant and is not needed at runtime.
- After a reboot, open the app or tap the tile once to resume Full-rotate. Apps that force their own orientation still win.

## Build

```sh
flutter pub get
flutter build apk --release --target-platform android-arm64
```

Release builds use the Android debug signing key (see `android/app/build.gradle.kts`), suitable for sideloading, not for Play Store submission.

Package: `com.example.shizuku_rotation`

Not affiliated with [Shizuku](https://shizuku.rikka.app/); uses its API for the optional one-tap setup.
