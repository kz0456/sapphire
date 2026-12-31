# What the Sapphire game client connects to

Everything online below goes to Sapphire's own service at **https://sapphireclient.com/api**, and nowhere else. There are two exceptions: the ffmpeg download you can allow in Clips, and server addresses. If your own DNS cannot find a server's address, the client also asks Cloudflare (1.1.1.1) and Google (8.8.8.8), which then see the server's name and your IP address. The client has no analytics or tracking.

| Feature | When | What goes to Sapphire |
| --- | --- | --- |
| Sapphire | Automatically with a Microsoft-backed Minecraft account | See below |
| Send logs (title screen, bottom left) | Only when you press Send | A zip of the parts you tick |
| Crash reports (1.8.9) | When Sapphire fails or the game crashes, in games started by Sapphire's launcher | A random install id, the failing part, the error message and stack trace |
| Share report online (crash screen) | Only when you press it | The crash report text; you get a link anyone with it can open |
| Screenshot Share button (Screenshot Message Enhancer) | Only when you click Share | The picture; you get a link anyone with it can open |
| Follow real sun (Time Changer) | While that setting is on, once a day | A request; Sapphire estimates a rough position (about 10 km) from its IP address with an offline database and answers it. Nothing about it is stored |
| Discord Status (module, off by default) | While the module is on | Nothing to Sapphire: the game talks to the Discord app on your PC |

## Sapphire

**Sign-in:** the game asks Sapphire for a one-time code and joins it at Mojang's session server with your Minecraft login, as it does for an online-mode server. Sapphire then asks Mojang whether your account joined it. Your Microsoft or Minecraft access token goes to Mojang only, never to Sapphire. Offline accounts cannot use these features.

The game reports presence about every 15 seconds. The report includes your client version, Minecraft version and renderer. Your server address is not part of this report. Presence expires after 45 seconds without an update.

The game checks nearby players and the player list by Minecraft UUID. The 1.7.10 list supplies names instead. Other Sapphire players can see your badge and selected cape while you are online. Display settings change which badges and capes you see.

To request removal of account data, contact help@sapphireclient.com.

## Media player

This optional HUD reads the current title, artist, playback time and cover from your system. Track details stay on your computer. A screenshot you share can include the HUD.

## Clips

Recordings and videos stay on your PC; Sapphire never uploads them. A recording holds what your game received, so it contains the names, skins and chat of other players and the address of the server. Your microphone is only in it if you switch that on.

Videos are made with ffmpeg. If your PC does not have it, Clips asks first and then downloads it from its publisher on GitHub, or from https://sapphireclient.com/downloads/ffmpeg if GitHub cannot be reached.

## Uploads and how long they are kept

| Upload | Who can see it | Kept |
| --- | --- | --- |
| Send logs zip, crash reports | Sapphire's team only | 30 days |
| Shared crash report | Anyone with the link | 30 days |
| Shared screenshot | Anyone with the link | 90 days |

Send logs takes game chat out of the game log and scrubs sign-in secrets; you choose the other parts. Uploads keep a salted hash of the address they came from (for abuse limits and removal requests), not the address itself. No access tokens are ever sent to Sapphire or written to its logs.
