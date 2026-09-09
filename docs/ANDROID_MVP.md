# Android MVP

The native Android MVP accepts a Meowdoku screenshot and solves it on-device.

## Flow

```text
Screenshot / Share sheet
        ↓
    Bitmap decode
        ↓
Colored-cell component detection
        ↓
N×N grid reconstruction
        ↓
Region / cat / X classification
        ↓
Constraint solver
        ↓
Solution overlay + coordinates
```

## Current behavior

The detector is intentionally lightweight and dependency-free. It relies on the flat, saturated colour blocks used by the Meowdoku UI seen in the development screenshots. It estimates cell centres from connected coloured components, clusters the cell colours into N regions, and uses simple pixel geometry for cat/X recognition.

This is an MVP, not yet a guaranteed recognizer for every display density or theme. When confidence is insufficient, the app should eventually stop before presenting an incorrect solution; the next milestone adds per-cell confidence and a correction UI.

## Android build

The project uses:

- Android Gradle Plugin 9.4.0
- Kotlin 2.4.20
- compileSdk/targetSdk 37
- Jetpack Compose BOM 2026.08.00

Open the repository in a current Android Studio and run the `app` configuration.
