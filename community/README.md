# Send in a world

Did you build a parkour, a town or an adventure? Send it in, and everyone can add it to their server from the launcher. You are named beside it.

## With the launcher (about two minutes)

1. Open **Worlds**, then **Send in a world for everyone**. Choose a world of your server, or any other one on your computer.
2. Say what it is: name, kind, one sentence and your name. Press **Make the file**. The file is in your Downloads, in the folder `Cubora`.
3. Send it, whichever you like:
   - **Discord:** join [our server](https://discord.gg/YEbB3juR5r), open a ticket and drag the file in. We do the rest.
   - **GitHub:** open [the upload page](https://github.com/RuitDev/cubora/upload/main/community/worlds), drag the file onto it, and press **Propose changes**, then **Create pull request**. It takes a free account.

## Good to know

- **Only the map goes in:** land, buildings, mobs and chests. Players, plugins and data packs stay out, and the launcher leaves them out by itself.
- **Your own work:** send in what you built or may share. Everyone may play it, change it and pass it on, under the [licence of the project](../NOTICE.md).
- **Size:** up to 25 MB on GitHub. The file has all land that anybody ever walked over, so a new world with only your building in it stays small. For larger ones ask on Discord.
- **Version:** a world works on the Minecraft you made it in and on newer ones.
- **Where players arrive:** the world spawn. Set it with `/setworldspawn` before you make the file.
- **An update:** send in a file with the same name.

## What happens then

A check looks whether the file holds only a map. Someone plays it, and once it is merged, it is in the launcher of everybody within minutes, without a new version of Cubora.

| Kind | How it is set when somebody adds it |
|---|---|
| Parkour, something built | No monsters, no explosions, always day, and only operators can change blocks within 128 blocks of the spawn |
| Adventure | No explosions, and only operators can change blocks within 128 blocks of the spawn |
| Survival | Nothing is changed |

All of this can be changed on the **Worlds** page.

## Without the launcher

A zip with these files at its top, and nothing else:

```
world.json
level.dat
region/   entities/   poi/                      the Overworld
DIM-1/region/ …   DIM1/region/ …                the Nether and the End, if they matter
```

```json
{
  "name": "Jungle Jumps",
  "by": "Your name",
  "text": "30 jumps through a jungle temple",
  "type": "parkour",
  "minecraft": "1.21.11",
  "spawn": [0, 80, 0]
}
```

`type` is `parkour`, `building`, `adventure` or `survival`. To check it: `npm ci --prefix launcher`, then `node tools/community-worlds.js`.
