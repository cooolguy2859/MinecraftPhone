# Minecraft Phone

An iPhone-inspired **client-side only** smartphone interface for **Minecraft Java 1.21.11** using Fabric.

## Get and use the phone

- Type **`/phone`** to toggle the offhand phone visual on or off. The command does not give or remove an inventory item.
- **`/phone on`** shows the phone over your offhand; **`/phone off`** hides it.
- Your real offhand item stays equipped and usable. Its rendered appearance is covered by the phone while the visual is enabled; the inventory slot and item data are untouched.
- Press **P** to open the phone interface. Press **H** to toggle the phone visual. Both keys can be rebound in **Options → Controls → Key Binds → Minecraft Phone**.
- Opening the phone is keybind-only; right-click is not intercepted.

The `/phone` command is registered by Fabric's client-command API and runs locally. No server mod, plugin, command, crafting recipe, or server permission is required. Only you see the cosmetic phone; other players are not sent a fake item.

## Apps and features

- iPhone-style lock screen, status bar, four-column home screen, app icons, dock, and phone frame.
- **TikTok:** Opens TikTok's real website in an embedded Chromium browser. It can show the public For You experience where TikTok makes it available.
- **YouTube:** Opens the real YouTube website in the same embedded browser system.
- Both websites handle their own sign-in pages. The mod does not collect or store passwords. Cookies and website data are kept in the local browser profile so sites may remember signed-in sessions.
- The ↻ button reloads the current page. The ↗ button opens that site in your normal browser if an embedded page does not work.
- Online player contacts from the current server player list.
- Messages sent with the server's standard `/msg` command.
- Calls screen with **Voice Call** and **FaceTime** modes, player selection, and a group layout for up to three people total (you plus two other players).
- Camera button that saves a Minecraft screenshot into the normal `.minecraft/screenshots` folder.
- Gallery list showing recent screenshot file names.
- Changeable phone cases and wallpapers.
- Music-player interface preview.
- Notes text field, date calendar, and a local Gram-style demo feed.
- Playable mini Tetris (arrow keys to move/drop, Space to rotate, R to restart).

## Phone resource pack

The phone model and purple screen texture are included in the mod automatically. The separate **MinecraftPhone Resource Pack** ZIP is also provided so you can customize or override the phone's appearance. It is made for Minecraft Java 1.21.11.

## Browser setup and limitations

The first time TikTok or YouTube opens, the mod downloads the platform-specific JCEF/Chromium runtime. An internet connection is needed for this setup and to browse either site. The downloaded engine and persistent browser profile are stored inside `.minecraft/minecraftphone/`.

The sites control their own feeds, login prompts, verification steps, and availability. Some services may restrict sign-in or playback in embedded browsers; use the ↗ button to switch to your regular browser in that case. TikTok may show logged-out content differently from a signed-in feed. The browser profile is local to this Minecraft installation.

This is still a client-side phone interface, not a full mobile operating system. Messages are sent through the current server's `/msg` command; replies are shown by the server's normal chat UI. The call screens are currently interface previews only: they do not transmit live voice, webcam video, or another player's F5/game camera. A client-only mod cannot relay another player's view on its own; real calls need an external peer-to-peer/signaling and media service. No server plugin is included. The music page is an interface preview and does not stream music. The gallery lists screenshot files but does not yet render image thumbnails. Gram and marketplace are local UI previews, not a shared social network or trading backend.

## Build

Requires JDK 21 and Gradle 9.9.3 or compatible:

```bash
gradle build
```

Output: `build/libs/MinecraftPhone-0.1.0.jar`
