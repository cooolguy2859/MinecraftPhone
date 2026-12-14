# Minecraft Phone

An iPhone-inspired client-side smartphone interface for **Minecraft Java 1.21.11** using Fabric.

## Open the phone

Press **P** in a world. The key can be rebound in **Options → Controls → Key Binds → Minecraft Phone**.

## Included in the first build

- Phone lock screen, status bar, home screen, app icons, dock, and phone frame.
- Online player contacts from the current server player list.
- Messages sent with the server's standard `/msg` command.
- A call-screen preview for selecting an online player.
- Camera button that saves a Minecraft screenshot into the normal `.minecraft/screenshots` folder.
- Gallery list showing recent screenshot file names.
- Changeable phone cases and wallpapers.
- Music-player interface preview.
- Notes text field, date calendar, and a local Gram-style demo feed.
- Playable mini Tetris (arrow keys to move/drop, Space to rotate, R to restart).

## Current limitations

This is the first playable UI build, not a full mobile operating system. Messages are sent through the current server's `/msg` command; replies are still shown by the server's normal chat UI. The call screen is a visual preview only: live voice/video requires a compatible voice service and server integration. The music page is an interface preview and does not stream music. The gallery lists screenshot files but does not yet render image thumbnails. Gram and marketplace are local UI previews, not a shared social network or trading backend.

## Build

Requires JDK 21 and Gradle 9.9.3 or compatible:

```bash
gradle build
```

Output: `build/libs/MinecraftPhone-0.1.0.jar`
