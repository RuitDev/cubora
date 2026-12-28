# Several worlds on one server

The module `worlds` puts several game worlds on one server: survival beside Skyblock, Lifesteal and creative, for example. Each world has its own features, rules and items. The module is off by default.

## For server owners

```
/settings set worlds.enabled on
/worlds create lifesteal
/worlds create skyblock
```

The server pauses for 5 to 20 seconds while a world is made, and its log may say that it did not respond; that is Minecraft looking for a good spawn. The Overworld, the Nether and the End are made one after the other, and commands typed meanwhile wait for their turn. **Nobody can join while worlds or the lobby are being made:** they read "Still building the worlds, try again in about a minute." With the first extra world the [hub](CODE_MAP.md) is switched on and built as a lobby, and every mode gets a figure there (`worlds.lobby` switches this off). A mode with several worlds has one figure, which opens a menu to choose.

| Kind | What it is | Starts without |
|---|---|---|
| `survival` | An ordinary world with its own Nether and End | |
| `lifesteal` | Survival where a kill takes a heart (module `hearts`) | claims, the double ender chest |
| `hardcore` | Survival with a few lives (module `hardcore`); never in the same world as `lifesteal` | homes, random teleport, money, the double ender chest, kits, daily rewards, quests, crates |
| `creative` | Flat land where everyone builds in creative mode | money, claims, achievements, kits, daily rewards, quests, crates |
| `plots` | Creative building on plots (module `plots`), once per server | money, claims, achievements, kits, daily rewards, quests, crates |
| `skyblock` | Islands in the sky (module `islands`), once per server. Everyone starts on the same one | money, claims, random teleport, the double ender chest, kits, daily rewards |
| `crystal` | Crystal SMP: survival with crystal fights. Switches on money, shop, orders, auction house, bounties, homes, teleport requests, random teleport, trading, combat log and teams for this world | claims, spawn protection |
| `fun` | Challenges: survival where something is different (module `twists`). Nothing runs until somebody picks one: [TWISTS.md](TWISTS.md) | money, claims, spawn protection, kits, daily rewards |
| `oneblock` | One block in the sky that comes back (module `oneblock`): [TWISTS.md](TWISTS.md#one-block) | claims, spawn protection, random teleport, lifesteal, hardcore |
| `manhunt` | Runners against hunters on a new map each round (module `manhunt`), once per server: [TWISTS.md](TWISTS.md) | homes, warps, teleport requests, random teleport, money, trading, kits, claims, spawn protection, daily rewards, achievements |
| `duels` | The lobby of the duels, once per server (module `arenas`). A figure for every game: 1v1 with a kit, Bridge, Fireball, Sumo, Spleef, TNT Run, free-for-all, team fights and Capture the Flag. Cubora builds the maps; matches take place in the same world. `/duels` goes there | nothing to switch: players bring and lose nothing |
| `chaos` | Crystal Chaos, once per server. Jump into the hole, drop into the arena with crystals, mace, elytra and totems, and fight everyone. After a death you are back at the hole. Leaving during a fight counts as a death | nothing to switch: players bring and lose nothing |
| `parkour` | Four ready courses with checkpoints and best times around a meadow, once per server. From there also into the endless parkour | nothing to switch: players bring and lose nothing |
| `endless` | Endless jumping courses over the void, once per server. Players run at once, can race a friend, and have no hunger, no damage and items of their own | nothing to switch: players bring and lose nothing |

- `/worlds add <mode>` makes another world of a mode that can have several (such as `survival2`), with its own map and items.
- When `shop` or orders are on, each world has a figure for them near its spawn, and players who enter the world arrive at the spawn instead of where they last were (`worlds.spawn-figures`). `/worlds setspawn` moves the spawn, `/worlds figure <shop|orders>` puts a figure where you stand (`reset` undoes it). Skyblock and One Block worlds only have figures you placed.
- `/kiteditor` sorts the items and the hotbar of every kit, and holds three kits a player makes on their own, for **Own kit** in the duels and for friends. `playerdata export <player>` in the console prints what a player saved (kits, hotbars, settings) as one line, and `playerdata import <player> <that line>` puts it into another server.
- `/worlds transfer <player> <from> <to>` moves a player's items between two worlds of the same mode. It swaps the two, so nothing is lost. The player must be online and in neither world; places and beds stay where they are.
- **A game mode of your own:** `/worlds`, then **New game mode**. Choose what it should be like, give it a name and a picture, and change its features and rules on the same screens. `/worlds look <world> look|icon|about <value>` sets the mob of its figure, its picture and its sentence by command (`reset` undoes it).
- `/worlds create <kind> [id] [name]` makes a world. The id becomes part of its folder name, `cubora_<id>`.
- `/worlds set <world> <feature> on|off` switches a feature for one world. What needs that feature follows: without `economy` there is no shop. If the feature was off on the whole server, it is switched on and stays off in the other worlds.
- `/worlds set <world> <rule> <value>` changes `pvp`, `difficulty`, `keep-inventory`, `nether` and `end` (off: nobody gets in, and who is inside is brought out; the module `mainrules`), `always-day`, `clear-weather`, `monsters`, `mob-damage`, `fall-damage`, `explosions` (off in creative and plots at first: TNT can't be lit there, also not by redstone, dispensers or minecarts), `twist`, `spawn-protection` (`off` or how many blocks around the spawn only operators can build) in Skyblock `islands` (`together` or `own`; who has an island keeps it) or, in One Block, `oneblock` (`choose`: every player says at the first visit, `together` for one island, `own` for one per player).
- `/keepinventory`, `/nether` and `/end` with `on` or `off` change the world you are in, and every world but Manhunt with `all`. A new world takes keep inventory over from the server.
- **Falling off:** in Skyblock and One Block who falls into the void is put back on the island with everything they carry (`islands.void-rescue`, `oneblock.void-rescue`).
- `unlocks` (`/unlocks`) lets better gear unlock day by day, or minutes after the world began. The time counts for each world by itself.
- `gearlimits` sets the best armor and tools (iron, diamond or netherite) and the highest level of each enchantment. What a player already has is brought down to the limit too.
- Survival worlds start on open, even land beside a village when there is one near.
- A new world begins in the morning for whoever comes in first, and after the first death there no night follows. Creative worlds, plots and the lobby stay in daylight until you change `always-day` (`hub.always-day` for the lobby).
- `/worlds info <world>` shows what is on. `/worlds rename`, `/worlds remove` and `/worlds restore` do what they say; removing never deletes files.
- `/worlds renew <world> new [seed]|same` starts a world from the beginning, on a new map (with a seed, also words, if you give one) or on the same one untouched. Everyone starts there without items. The old map stays in its folder, and what players had stays in the database. In Skyblock every island is given up instead. Plots can be started over while nobody has one, which is how they get another size (`plots.size`, 64 blocks at first, and `plots.road`). `plots.limit` says how many plots there are for everyone together, `plots.max` how many one player may own; plots of one owner next to each other are joined, with the road between them. Not for Manhunt.
- `/worlds plain <world>` switches off everything Cubora adds to a survival world.
- `/worlds build <world> <file>` puts a building at the spawn, and `/worlds build lobby <file>` makes it the lobby (`/worlds build lobby village` goes back). Files go into `plugins/Cubora/builds`: `.schem` from WorldEdit, or `.nbt` from a structure block. Only blocks are placed, no text on signs and nothing in chests.
- Players use `/worlds` or the figures in the lobby. They come back to where they last were in that world.

**Every world has its own** items, ender chest, XP, health, game mode and bed. `worlds.separate-items` switches that off, except for creative, fun and Manhunt worlds: their items never leave them. In these worlds the shop, chest shops, auctions, banknotes, the double ender chest and crates can't be switched on, because free items would become money.

**Money and homes are separate too:** every world has its own balance, bank and list of homes. When a server gets its second world, or updates from a version with one wallet for all, what players have stays in the main survival world. `/worlds main <world>` chooses which survival world that is; achievements are only earned there.

**All worlds share** profiles, friends, clans, chat, moderation and the server level (`/level`), which grows by playing anywhere. The player list shows who is in which world, and a title says where you arrive (`worlds.show-mode`). Things waiting in `/collect` can be picked up in every other world.

**Starter kits and daily rewards never come in the lobby, and money can't be seen or used there.** The starter kit is given on the first visit to the main world, and once in every other world where kits are on.

Switching the module off gives everyone their survival items back. The worlds and what players have in them stay stored.

## For the launcher and other programs

Typed on the console, every command that changes something ends with exactly one line, `Cubora worlds done: <text>` or `Cubora worlds failed: <text>`. When players can join, the console says `Cubora is ready: players can join.`: a few seconds after each start, and again after new worlds or the lobby were made. Creating a world that exists with the same kind is `done`, so it is safe to repeat.

`worlds json` prints one line `Cubora worlds: {...}` and then `count` lines `Cubora world: {...}`:

```json
{"version":1,"lobby":"none|building|ready","count":2,"kinds":[{"id":"skyblock","name":"Skyblock","about":"...","many":false,"exists":true}]}
{"id":"skyblock","name":"Skyblock","kind":"skyblock","main":false,"loaded":true,"removed":false,"online":0,
 "key":"minecraft:cubora_islands","worlds":["cubora_islands"],
 "features":[{"id":"economy","name":"Economy","about":"...","on":false,"server":true}],
 "rules":[{"id":"pvp","name":"Players can fight","about":"...","type":"switch","value":"on"},
          {"id":"difficulty","name":"Difficulty","about":"...","type":"choice","options":["peaceful","easy","normal","hard"],"value":"easy"},
          {"id":"twist","name":"Funny twist","about":"...","type":"choice","options":["off","random","tiny"],"labels":{"off":"No twist","random":"Random","tiny":"Tiny players"},"value":"random"}]}
```

`on` says whether a feature works in this world right now, `server` whether its module runs at all, and `"locked":true` that it can't be changed here. `ownLobby` in the first line is there when the owner uploaded a lobby. `seeded` says whether `renew` takes a seed, and `seed` is the one of the map. `renew`, `plain` and `build` say whether these commands work for a world. `worlds build` answers when the building stands, which can take minutes. `labels` holds names to show for options and is only there when they differ from the ids. `options` has only what works on this version of Minecraft. Setting `twist` also switches the module `twists` on. `key` is what Minecraft's own `execute in` takes. The order of the fields is not fixed. Within one `version` fields are only added.

## In the code

`WorldBook` holds the worlds and switches and is pure. `WorldGate` keeps events of a world away from a module that is off there, and `CommandGate` its commands, so the modules themselves know nothing about worlds; a new feature joins by being listed in `WorldBook.FEATURES`. Joining, leaving, teleports, chat and everything about open inventories always reach a module. `WorldKeeper` changes the items: the old ones are stored first, then replaced together with a mark in one save of the player file, so a crash neither loses nor doubles anything.
