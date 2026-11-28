# Mazda CX-30 JV Console

A second-screen app for the phone while Android Auto runs on the car screen:

- Google Maps' own turn arrow, distance and street, read from its navigation notification (Waze too)
- Big GPS speed in mph or km/h
- Speed alert: the number turns red and beeps once
- Blue design, keeps the screen on, works in portrait or landscape

## Install on your phone

1. Open the **Releases** page of this repository on your phone and download `CX30-JV-Console.apk` from the newest build.
2. Tap the file. If asked, allow your browser to install unknown apps.
3. Open **CX-30 JV Console** and allow location.
4. Tap **Arrow access** and turn on CX-30 JV Console.
   - If the switch is greyed out ("restricted setting"): go to Settings > Apps > CX-30 JV Console, tap ⋮ (top right) > **Allow restricted settings**, then try again.
5. Start navigation in Google Maps (on Android Auto), then open this app on the phone.

## How it builds

Every push to `main` builds the app on GitHub Actions and publishes the APK as a new release.
