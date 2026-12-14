# MinecraftPhone

An iPhone-inspired client-side phone interface for Minecraft Java 1.21.11 using Fabric.

## Controls

- `/phone` toggles the cosmetic phone over the offhand. It does not add or remove an inventory item.
- `/phone on` enables the phone visual; `/phone off` hides it.
- Press **P** to open the phone UI and **H** to toggle the phone visual. Both keys can be rebound in Options → Controls → Key Binds → Minecraft Phone. Right-click remains normal Minecraft interaction, including while the phone visual is enabled.
- The real offhand item remains equipped in the inventory; only its rendered appearance is replaced.

The command and phone display are client-side. No server plugin, crafting recipe, or server permission is needed.

## Apps

- TikTok and YouTube run in an embedded Chromium surface drawn inside the phone screen. Cookies and website data are stored in the local browser profile. The mod does not collect website passwords.
- The embedded browser is configured for a phone-sized viewport. App content is clipped to the glass area; the websites still control their own feeds, sign-in, verification, and playback behavior.
- Contacts show online players. Messages use the server's normal `/msg` command.
- Calls use an embedded Jitsi room. Start a call from Calls and send the generated room code to invitees; they join from Calls → Join Room. Both players need internet access and compatible microphone/camera permissions for voice or video.
- Camera displays the live rendered Minecraft world in the phone and saves captures to `.minecraft/screenshots`. It is not a physical webcam.
- Gallery lists recent screenshots. Cases, wallpapers, clock/time-zone preferences, notes, calendar, Tetris, and the local Gram demo are also included.

## Browser setup

The first time TikTok or YouTube opens, the mod downloads the JCEF/Chromium runtime. Internet access is required. The runtime and browser profile are stored in `.minecraft/minecraftphone/`.

Third-party website layouts and sign-in requirements can change. Some features on those sites may be restricted in an embedded browser even when the page itself loads.

## Current limitations

This is a client-side phone UI, not a full mobile operating system. Calls rely on the embedded Jitsi service rather than Minecraft's server networking. The Camera app previews the local Minecraft world render, not another player's camera. Music is currently an interface preview and does not stream audio. Gallery currently lists screenshot filenames instead of showing image thumbnails. Gram is a local demo feed, not a shared social network.

## Build

Requires JDK 21 and Gradle 9.9.3 or compatible.

```bash
gradle build
```

Output: `build/libs/MinecraftPhone-0.1.0.jar`.
