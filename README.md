# Drive Home

A home screen for Android car displays, set up for a Toyota Corolla GLi 1.6 (2014). Runs on Android 5 and newer.

![Home screen](screenshots/home-screen-map-2.3.png)

- Speed, drive distance and time, outside temperature and clock
- Live map (OpenStreetMap), music controls and volume
- Spoken greeting when the car starts and goodbye when it stops
- Engine readings and fault codes with an ELM327 OBD adapter
- App list and 0 to 100 timer

## Install
Copy `release/DriveHome-2.4.apk` to a USB stick, open it on the car screen, then allow the four items at the top of Settings.

## Build
`KS=/path/to/key.jks KS_PASS=... VER=2.5 CODE=9 ./build.sh`

`T` must point to a folder with aapt2, an Android framework jar, android-all.jar and the jadx jar (see `build.sh`). `test/run.sh` runs the simulated tests.
The signing key is not in this repository. Updates only install over the current app when signed with the same key.
