# Your own sounds

On the launcher's **Sounds** page you play the sounds of the game yourself. It names one, such as the pig, you record your oink, and every pig on your server sounds like you.

## How it works for you

1. **▶** plays the original and shows its wave. Pick a **Microphone**, press **Record**, make the sound, press **Stop**. **Use a file** takes an mp3, wav or ogg instead, for example a voice message from a friend.
2. Listen to it and press **Keep it**. Silence is cut off, and it is made as loud as the other sounds.
3. If the server is on, press **Send now** once you are done. Otherwise players get the sounds at the next start.

A sound can have up to ten recordings, for example one from each friend. The game picks one by chance each time.

## The challenge: Be the sounds

Choose the twist **Be the sounds** for a world, press **Start** in the chat there (`/challenge start`), and play as usual with your friends. As soon as somebody hears a sound that nobody has recorded yet:

1. The game stops for everyone in that world: nobody can move, mobs and time stand still, nobody takes damage.
2. A name is drawn from those who play there.
3. That player gets a window with the original sound, its wave, a list of microphones and 90 seconds.
4. Everyone gets the new sound, sees 3, 2, 1, and the game goes on.

- On the computer where the launcher runs the server, the window is the launcher's own. It comes in front of the game and goes away after. Everyone else gets a **link** in the game that opens a page in their browser; it asks for the microphone once. The page needs https, so it comes from this project's website, and the recording goes to your launcher through a tunnel of Cloudflare, locked with a key that is only in the link. **Friends record in their browser** on the Sounds page switches that off; then only the player at the launcher's computer is drawn.
- After each recording Minecraft loads its sounds anew, which shows everyone a loading screen for a few seconds. The game is still stopped then.
- `/sounds skip` (operators) ends a turn. `sounds.record-seconds` is the time to record, `sounds.pause-seconds` the least time between two turns.
- Players on phones and consoles play along but are not drawn.
- The server has to be started by the launcher.
- **Start over** on the Sounds page deletes all recordings, so that the challenge begins again.

## While you play

Type `/sounds` in the game, pick a sound and press **Record it**. Your browser opens a page where you record; send it and go back to the game. Nothing stops for anyone. `/sounds record pig` goes straight to one sound.

- Every player can do this. Switch off `sounds.anyone`, and only operators can.
- Minecraft only plays a new sound after it has loaded its sounds anew, and that shows a loading screen for a few seconds. So nobody gets it at once: it comes by itself at the next respawn, change of world or join. **Hear it now**, the line in the chat or `/sounds load` loads it right away.
- The launcher has to run the server, with **Friends record in their browser** on (Sounds page). The first recording can take a minute to open. Without it, an operator at the launcher's computer gets the Sounds page of the launcher.
- Phones and consoles hear nothing of it and can not record.

**Say something live:** while the server runs, **Record and play** on the Sounds page records you and plays it to everyone at once. A shortcut for it can be switched on there; it is off at first. Players see the loading screen for a few seconds, because Minecraft fetches the sound first.

## How it works for players

Minecraft asks at joining whether to download the server's resource pack. Whoever presses **Yes** hears the sounds, only on this server. Whoever pressed No is not asked again: in the server list, choose the server, press **Edit** and set **Server Resource Packs** to **Enabled**. With `sounds.required` nobody can play without them.

Players need nothing else. The pack comes through the same address and port as the game.

## Good to know

- Recordings are in `plugins/Cubora/sounds` in the server's folder. They are in backups and move along with the server, also to a hosting provider.
- Everyone who joins gets the recordings on their computer. Ask people before you use their voice, and do not use music or clips that belong to others.
- The launcher uses the microphone only while you record or while it is your turn. Recordings go only to the players of your server.
- Before Minecraft 1.20.3 a player can only have one resource pack. If you also set one under Server settings, that one wins and your sounds are not sent.
- Behind a proxy such as Velocity or BungeeCord, and at providers that check what comes through the port, the download can fail. Then put `pack.zip` on the web and set its address: `/settings set sounds.address https://...`. Set it again after a change.
- Without the launcher, any resource pack named `pack.zip` in that folder works: switch on the module `sounds`, then `/sounds reload`.

## For developers

- `launcher/src/main/core/sound-list.json` has the sounds that can be recorded, one line each. The first event has to exist since Minecraft 1.20.1; add events of newer versions after it. `subtitle` is only needed where Minecraft's own subtitle has another name than the first event.
- `core/sounds.js` trims, encodes to Ogg Vorbis (the only format Minecraft plays) and builds the pack.
- The original sounds come from Mojang when they are played for the first time (`core/game-sounds.js`). They are never part of Cubora.
- The challenge: `SoundTurns` in the plugin runs a turn and talks to `core/sound-turns.js` in the launcher through the console. `renderer/recorder.js` is the recorder for the launcher and for the friends' page, `phone-app/web/record.html`.
- `/sounds` in the game: `SoundWishes` in the plugin, `wish` in `core/sound-turns.js`.
- In the plugin, `PackDoor` stands first on each new connection. It answers a web request for exactly this pack, and steps aside for everything else.
