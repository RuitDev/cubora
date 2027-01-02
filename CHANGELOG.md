# Changelog

## [Unreleased]

### Launcher
- **Sleep when nobody plays** can now be chosen while phones and consoles can join. Phones and consoles cannot wake such a server by joining, and the launcher says so where you choose it and while it sleeps. If you had chosen a sleep time before letting phones in, it now applies.
- **/wake on Discord**: while the server sleeps, the launcher answers for your bot, and anyone on your Discord server can wake it.

## [1.0.0-beta.20] - 2027-01-01

Your server's files, its lag and its history, in the launcher. Everything of beta 19 is in it too: new worlds no longer stop the server. Still a **beta**: keep backups.

### Launcher
- **Files**: look around in the server's folder and change its files. Settings files (`.yml`, `.properties`, `.toml`) open as a simple form with switches, or as text. The launcher warns about mistakes before it saves and keeps the last ten versions of every file. You can also add, rename and delete files.
- **Problems and lag**: **Find the lag** watches the server for ten seconds and says which plugin, or which part of Minecraft, takes the time, where the crowded places are and what to do. The same page counts what goes wrong often, searches the logs of all days, and copies a report for someone who helps with one button.
- **History**: who joined, for how long, who left, and which commands staff used, as far back as the logs go. What is changed in the launcher or on a paired phone is in it too. Passwords and private messages are left out.

### Playing
- `/cubora lag` finds what makes the server slow, for those at a hosting provider without the launcher.

## [1.0.0-beta.19] - 2027-01-01

A fix for new worlds that stopped the server, inviting friends with rights of their own, and a map of your world in the browser. Still a **beta**: keep backups.

### Friends
- **Invite friends**, a button on Home and a page of its own: one press copies an invitation with the link, and the page behind the link also shows how to get Cubora and give it a star.
- You choose what each friend may do: **Only play**, **Start and stop**, **Help** or **Everything**. The launcher checks every press, and you can change or take back a right at any time.
- **Share** says plainly that whoever runs the server has all of its files. New: **Friends bring back only the world**. With it, operators, who may join, plugins and server settings on your computer stay as you have them.
- Home and the invitation page say what to do when your computer is off: friends can take turns running the same server.

### New switches
- **Only linked players may join** (off by default): switch on `accounts.require-link` under **Features**, Linked accounts. Others get a code to send to the Discord bot. Operators always get in.
- **Web map** (off by default): a switch on the launcher's **Home** page. Anyone with the link can see the map while the server is on, without a domain or router settings.

### Phones and consoles
- The launcher looks for the newest Geyser, Floodgate and ViaVersion when a server starts, because phones update Minecraft by themselves.
- When a phone could not join because of its version, Home says so, with a button that updates and restarts.

### Changed
- Home is shorter: the console and the details for joining fold open.

### Fixed
- Making a new world could stop the server, most of all on a slower computer: looking for a nice place to start took minutes when that kind of land was far away. It takes seconds now, and gives up in time.
- With old combat (1.8) on, a spear could jab without a pause, so **Lunge** carried players through the air. Spears now work as in today's Minecraft there too.

## [1.0.0-beta.18] - 2026-12-31

Vanilla, Cubora or mods as the first choice, modpacks that friends get too, talking with whoever is near you, Lifesteal teams and your own recipes. Still a **beta**: keep backups.

### Setting up
- **Run on my PC** first asks what kind of server you want: **Vanilla**, **Cubora** or **Mods**.
- **Vanilla** is normal Minecraft with small extras such as `/home`, `/tpa`, `/trade` and friends. Each has its own switch, and with all of them off it is pure Minecraft. It replaces **Plain Minecraft**.
- **Mods**: a server for a modpack from Modrinth in one click, or for your own Fabric, NeoForge or Forge mods. Most of Cubora's features do not work on it, and the setup says so.
- One world or several is a page of its own now, with a picture of where players go.

### Discord
- **Voice by distance**: talk on Discord with the players near you in Minecraft. Switch it on with `/voice nearby` or in the launcher's Discord settings, join the **Nearby voice** channel, and the bot moves you together with whoever is close. Players need nothing but Discord and a linked account. It is off until you switch it on.

### Playing
- **Lifesteal teams**: teammates take no hearts from each other, `/hearts give` passes one on, and `/hearts teams` shows which team has the most. A new Lifesteal world has teams on.
- **Custom recipes** (off at first): staff make crafting recipes by clicking in `/recipes`, also for a renamed or enchanted item, and players look them up there.
- **Endless Parkour** is a part of **Parkour** now and no longer a mode of its own. A server that has one of the two gets the other.

### Servers with mods
- Friends get the same mods: they add your address on the Play page of their launcher and press **Get the mods**. When you change the mods, they get the change by themselves.
- **Save them as one file** makes a modpack for friends with another launcher.
- A small Discord bot: the chat both ways, who joins, dies or gets an advancement, and commands such as `/online`, `/start`, `/kick`.
- `!home`, `!tpa`, `!spawn` and `!back` in the chat.

## [1.0.0-beta.17] - 2026-12-31

A page for players without a server, plain Minecraft in the setup, and moving a server you already have. Everything since beta 14 is in it. Still a **beta**: keep backups.

### Setting up
- **Plain Minecraft** in the setup: a server without extras. Everything can be switched on later.
- **All on** no longer switches on the panel at the side of the screen.
- The bot step is one step: paste the token. A bot without a picture gives itself a name, picture, banner and description; one you dressed yourself stays as it is.
- Discord: choose **Friends**, **Community** or **Larger server**, or pick the parts yourself. The Minecraft connection is always in.
- On the last setup step, how many can play and the memory are no longer hidden under **More options**, and an empty Minecraft name stands out.
- **All servers** is easier to find in the menu.
- The phone code on the Home page can be hidden again.

### Discord
- Whoever linked their account on one of your servers does not do it again on another one with the same bot. Where Minecraft checks accounts it happens by itself; elsewhere the bot asks in a private message.
- `/link none` is for players without a Discord account. It replaces `/link skip`.

### In the game
- `/sounds` opens a menu: pick a sound, record it in your browser, and play on. Nothing stops and no game loads the new sound at a bad moment; it comes at the next respawn, or with **Hear it now**. `sounds.anyone` keeps it to operators.
- Duels: `/q` waits for several kinds of fights at once, and leaves the line again.
- Hearts can be crafted. `/hearts recipe` shows how, `/hearts settings` changes the recipe and the hearts at the start.
- Crystal Chaos: the ground can be blown up, there are more buildings, and after a defeat you come back on the ground of the arena.
- New worlds start in different good places: villages, cherry groves, meadows, beaches.

### First start and translating
- The first start asks for your language, your theme and normal or blocky titles.
- Translating is easier to find: send one file to an AI, get your language and your name on the project.
- A **Star us on GitHub** button in the menu, and the same friendly ask in the game, in Discord and on the phone page.
- Under the memory slider: how much this computer can spare.

### For players without a server
- New page **Play**: see who is on the servers you join, get a message when somebody comes on, put a server into Minecraft's list with one press, and invite a friend with a link.
- Copies of your singleplayer worlds, and **Play it with friends** to go on in one on a server.
- The phone app and page have the same list of servers, with **Open in Minecraft** where phones can join. This works without any computer.
- **Copy a link for friends** on the Home page: it shows who is on and how to join.

### Moving a server
- **Move my server here** asks where the server is now (Aternos, another provider, this computer, singleplayer) and says what to do there.
- A file or folder with only a world, as Aternos gives it, is taken too.
- Worlds from Minecraft 26 keep the items and progress of their players, and the setup asks for Microsoft accounts when the world was played with them.

### Phone app
- The app and page say on their first screen that the server runs on a computer, and where to get the launcher.
- It looks for updates by itself, and downloads and installs them in the app. Coming from an older app, download it in the browser one last time.

## [1.0.0-beta.15] - 2026-12-30

Says clearly that a phone cannot run the server. Still a **beta**: keep backups.

- The phone app and page say on their first screen that the server runs on a computer, where to get the launcher, and that the invitation link comes from there.

## [1.0.0-beta.14] - 2026-12-28

Small things that make a new server easier. Still a **beta**: keep backups.

- `/hub` takes you to the lobby at once, unless you are in a fight.
- **Popular** extras: teleports, warps, trading, friends and chat, troll commands and the staff tools; no starter kit, rewards or achievements.
- Own sounds is now **Own sounds survival** and hide among the sheep is the **Sheep challenge**, both with the game modes.
- The bot's status line names Cubora and its GitHub page.

- A new server is open to friends and phones from the start: whitelist and online mode off, password login, Bedrock and moderation on.
- The banner is shown whole, “Can my computer do it?” is a clear button, and its text for an AI says more.
- The e-mail field for inviting a friend no longer starts with “[object Object]”.

## [1.0.0-beta.13] - 2026-12-28

Easier for someone who opens Cubora for the first time. Still a **beta**: keep backups.

### Updating from beta 12
- Update the launcher with the button on its Launcher page. At the next start of your server it brings Cubora on the server up to date by itself, after a backup.

### Easier for a first server
- A helper in the corner says what to do, step by step, until you tell it to stop. It also explains how friends on computers and phones join.
- **New server** is now called **Run on my PC**.
- **Get an address** also starts the server.

### Skins and updates
- With online mode off, the server remembers skins, and `/skin` or `/skin <name>` brings one back.
- On Windows and the Linux AppImage the launcher updates itself when it opens. At the next start of the server it brings Cubora on it up to date, after a backup. Worlds, settings and players stay.

## [1.0.0-beta.12] - 2026-12-28

Money and homes for every world by itself, a lobby for all duels, Crystal Chaos, parkour courses, and a smaller, tidier Discord server. Still a **beta**: keep backups.

### Updating from beta 11
- Both updates are at the bottom of Server settings, under Updates: first the launcher, then the server's plugin with the server off. A backup before that is a good idea.
- **Money, homes and items are separate in every world now.** What players have stays: money and homes go to the main survival world.
- `/worlds main <world>` chooses the main survival world, where achievements are earned.
- A parkour world from before gets Endless Parkour next to it, and arenas beside the lobby get the lobby of the duels, at the first start.

### Launcher
- The game modes, the menu, the setup and the settings have icons. They are green, or the colour you choose on the Launcher page.
- The banner and the icon with the night landscape are on the start page, the program, the installer and the phone app.
- The menu groups have an arrow that shows whether they are open.
- **Anti-cheat** is one switch, in the setup and in Server settings: it adds GrimAC and hides ores from X-ray.
- Gear can unlock after 10 minutes up to 14 days. **Recommended** opens iron at once, diamond on day 3 and netherite on day 7.
- **Best gear allowed:** choose the best armor and tools, and how high Protection, Sharpness and other enchantments may go.
- The Discord pages are green like the rest, only their buttons are blue. Back goes one step back instead of leaving the Discord part.
- A new survival server starts with money, a starter kit, achievements and combat log protection; the other modes without money and kits.
- Fixed: the desktop widget could disappear for good after Windows or a wallpaper program restarted the desktop.
- **Look at a server** by its address, and ask its owner for access. The owner compares eight digits and chooses what you may do, on the Players page.
- **Can my computer do it?** An estimate for this computer or another one, and a text to ask an AI.
- **Sleep when nobody plays,** off at first. Whoever joins wakes the server up. A **daily restart** at a time you choose, also off at first.
- A crash is explained on Home in plain words, with a button to what helps.
- Connecting phones and consoles is one step at a time, and the launcher notices the copied text by itself.
- **Made by players:** worlds that others sent in, under Add a world. **Send in a world** makes the file for yours.
- A world you bring in has its own spawn also on newer Minecraft. `/worlds setspawn <world> <x> <y> <z>` does it from the console.
- After some time with friends the launcher asks once for a star, and shows where to find us.

### Duels, parkour and Crystal Chaos
- **Duels** replaces the minigames: one lobby with a figure for every game (1v1 with kits, Bridge, Fireball, Sumo, Spleef, TNT Run, free-for-all, team fights, Capture the Flag). `/duels` takes you there. Every map is new, in several looks.
- **Crystal Chaos**, a new mode: jump into the hole and fight everyone with crystals, mace, elytra and totems. After a death you drop in again.
- **Parkour** is a world with four ready courses, checkpoints and best times. **Endless Parkour** is a mode of its own next to it.
- `/kiteditor`: sort the items and the hotbar of every kit, and make three kits of your own.
- The launcher saves the kits, hotbars and settings of a player as a file and brings them in on another server: Players, **Kits a player made**. In the console: `playerdata export` and `playerdata import`.
- The figures in the lobby come in different sizes (Minecraft 1.20.5 and newer).

### Worlds and game modes
- Every kind of world starts with settings that fit it: money and kits in the main survival, money and the shop in Crystal SMP, a plain start in the other modes. Everything can still be switched for each world.
- New worlds, also the first one, start on open land beside a village.
- **Server level:** a score of its own, apart from Minecraft's XP, earned by playing in any world. `/level` shows it, and it gives a rank.
- **One Block** has ten phases, from the plains to the End, each with a gift at its start. Every player chooses at the first visit whether to share one block or have their own; `/oneblock shared` or `own` changes it.
- Skyblock and One Block have a figure each in the lobby. `/skyblock` goes straight to the island.
- Leaving during a fight counts as a death in every survival world, for 30 seconds after the last hit (`combatlog`). Crystals, TNT and respawn anchors count as hits.
- Shop prices are balanced anew. New in it: netherite, diamond gear, elytra and more for crystal fights.
- Fixed: clicking the Creative Plots figure with the compass in hand opened a second menu.

### In the game
- `/leave`, short `/l`, takes you out of whatever you play, back to the lobby.
- Vein miner: sneak and cut one log of a tree with an axe, and the whole tree comes down and a sapling is planted. The logs of buildings stay.
- The owner and operators have a crown before their name (`groups.crown`).
- `/admin` opens a menu with players, game modes, time, weather and settings. Whoever becomes an operator is told so.
- Password login: one window with the password twice, instead of typing commands.
- Menus stand in the middle of the screen. Only one rank stands before a name.
- The sidebar has the name of the server at the top.
- `/unlock` works like `/unlocks`.
- New feature `gearlimits`: the best gear and the highest enchantments, for the server or for one world.
- `unlocks` also counts in minutes.

### Own sounds
- New challenge **Be the sounds**: play with friends, and at every new sound the game stops for everyone. One of you is drawn, hears the original, sees its wave, picks a microphone and makes the sound. Then the game goes on, and that is how it sounds from now on. Friends on other computers record in their browser, from a link in the game.
- The Sounds page plays the original, shows both waves and lets you start over with one button.

### Trolls
- `/troll` has 30 pranks instead of 10: a creeper full of confetti, anvils, haunted doors, a rainbow sheep, giant and tiny players, animals upside down, a hole in the ground, a chicken swap and more, for one player or for everyone.
- Hidden things now turn into potatoes for a few seconds, and come back.
- Only the owner can troll, and whoever they allow with `/troll allow <name>`. Before, every operator could.

### Phone control
- The Android app fills the whole screen, also where the status bar was.
- **Give food** fills the hunger bar and keeps it full for a while.
- New for each player and for everyone together: give things, effects, a big text, and all the pranks. New in the world tab: the rules with several choices. New in the players tab: who may join.
- Far fewer messages in the game: operators no longer read every command of the launcher and the phone in the chat, and the countdown to a restart is two titles instead of five messages.

### Discord
- The whole server is built in one go: channels, messages, the version and player count at the top, and the live status. Nothing is added minutes later.
- A new server is smaller: IP, rules, news, chat, suggestions, tickets, three voice rooms and a staff area. **Extras** are switched on by category, before you press Build: memes, questions, events, giveaways, videos, fan art, trading, more voice rooms and others.
- The first channel shows how to join from Java and from Bedrock, each with its address and port. Bedrock has its own line at the top too.
- `cubora` is now `made-with-cubora`, in the first category with rules and announcements. Only admins and the bot write there, and every link is written out.
- Tickets are always part of a server that a new Minecraft server takes over, also when the channel was gone.
- A message in the suggestions channel becomes a post by the bot with ✅ and ❌, a number and a thread. Off under the bot's settings.
- When you link your account, your name on the Discord server becomes your Minecraft name, and the bot sends you your head with both skin layers as a profile picture. Each has its own switch.
- "Playing Cubora" has the Cubora icon.

## [1.0.0-beta.11] - 2026-12-27

A new setup, new menus, Crystal SMP and Parkour, and a Discord server that builds itself. Still a **beta**: keep backups.

### Updating from beta 10
- Both updates are at the bottom of Server settings, under Updates: first the launcher, then the server's plugin with the server off.
- The project moved to **github.com/RuitDev/cubora**. The page for phones moved too, so a phone that uses it has to be connected again after updating.
- Password login now asks at every join. If you had it on, tell your friends.

### Launcher
- The setup is five short steps. Modes are in four categories (Survival, Skyblock, Creative, Minigames), and you can make a mode of your own.
- The Nether, the End, iron, diamond, netherite and the elytra can each be open, open on a later day, or stay locked.
- Home shows how to join first, then how the server is doing, phone control and the console.
- **Start over** on the Worlds page gives any world a new map, also from a seed you paste. A server with one plain world has it too.
- One button builds the whole Discord server once the bot is invited. It deletes the old channels, after asking.
- Own sounds has its own place in the menu. Features of a world are short buttons by category.
- Far fewer explanations on every page; what is left is behind a small question mark.
- Fixed: the Worlds page on the phone did not open while the server was on. Switching moderation off in the setup no longer warns when there is no bot.
- The folder of a new server is named after it. The setup says so when your own name is still missing and the whitelist would keep you out.
- Without a second language there is no language question at the first start.

### Joining
- **Password login asks at every join**, also on servers that only let Microsoft accounts in (before, nobody was asked there). `login.everyone` off brings the old way back.
- **A calm arrival:** no questions or windows pop up any more. Mail, daily reward, deliveries, friend requests and the like come in one line, 15 seconds after joining or logging in.

### Game modes
- New: **Crystal SMP**, with money, shop, orders, auction house, bounties, homes, `/tpa`, `/rtp` and teams.
- New: **Parkour** as a game mode with a world of its own.
- New: game modes of your own. `/worlds`, New game mode: choose what it is like, a name, a picture and what it has.
- Duels: more kits, among them sword, axe and shield, crystal, potion and bow, beside Bridge and Fireball. `/games` shows every minigame that is switched on.
- Nothing starts by itself any more: a new Challenges world is quiet until somebody picks one.
- Walking into the Manhunt world puts you in the waiting area.
- New worlds start on open, even ground instead of treetops, gorges and frozen seas.
- Names: Land Claims, Team Land Claims (was Land claim) and Creative Plots. The "Crystal SMP" server profile is gone, since it is a game mode now.
- One Block says what to do when you arrive, and is no longer called Skyblock in the lobby.

### Lobby
- Fewer figures: one for each game mode you have, and one for the minigames.
- `/hub figures` switches each figure on or off.

### Menus
- Choosing an item is now a tidy chest with glass and category tabs: the shop, buy orders, the auction house and the game modes in the lobby. Everything else is a button screen with pictures and few words.
- Shop: click an item to buy 1, 16, 64 or any amount, or to sell. Seven categories, with crystal gear first. Sell everything asks first.
- Orders and the auction house: search, sort and choose any item from a list, and sell by clicking what you carry.
- `/worlds`, `/challenge`, `/games`, `/duels` and the setup are new screens.

### Creative Plots
- Plots of one player that lie next to each other are joined by themselves; the road between them becomes part of the plot.
- New setting `plots.limit`: how many plots the world has in all (0 is no limit).
- `/worlds renew <world> new <seed>` starts a world over from a seed.
- Whoever has no plot yet is told on the screen how to get one.

### Discord
- After you invite the bot, one button builds the whole Discord server. The old channels are deleted and made new instead of renamed. The bot shows the list and asks once before it deletes anything, and the new channels are made first.
- The bot now writes one welcome message instead of two: how to join, and where to go.
- "Start here" has a welcome channel, a live server status and the links to Cubora.

## [1.0.0-beta.10] - 2026-12-27

A small update. Still a **beta**: keep backups.

- Cubora is now by **Ruit**: the credit line in the launcher, in `/cubora about`, on the website and in the licence notice.

## [1.0.0-beta.9] - 2026-12-27

New menus, duels, parkour races, a shorter setup and a cleaner Home page. Still a **beta**: keep backups.

### Updating from beta 8
- Let the launcher update itself on the Launcher page. Then update the server's plugin on the Updates page, with the server off.
- The lobby village is built again once. A copy of the old one is kept.
- Old combat now behaves much more like 1.8. Each part has its own switch.

### Menus, shop and orders
- Menus are drawn as Minecraft's own button screens (1.21.6 and newer; older servers get a framed chest menu).
- `/settings` is now for every player: switch public chat, alerts, sounds, teleport requests, payments, vein miner and the panel on or off. Operators reach the server's settings from there.
- New: buy orders (`/order`), off until switched on.
- New: vein miner (sneak and break an ore or log), off until switched on.
- New "Crystal SMP" server profile. The shop of a new server has categories, with a Crystal gear one.
- `/troll` has lightning and cave noises, and the launcher's Players page can troll too.
- `/youtube`, `/tiktok`, `/instagram`, `/discord` and `/github` link to Cubora; the player list says "Made with Cubora".
- The "link your Discord" question is a screen you can skip with one click.
- The owner sees one rank in front of their name, not two.
- The world's name is no longer shown on arrival unless you switch `worlds.show-mode` on.

### Fighting, duels, parkour and Manhunt
- Old combat now fights like 1.8: knockback with sprint hits, sword blocking, critical hits while sprinting, slow healing, the old enchanted golden apple, pushing rods, snowballs and eggs, Sharpness damage, and no off-hand or shields. Each part has its own switch.
- New `/duels` menu: 1v1 duels with a choice of four kits and 1.8 or modern combat, bridge duels, bridge practice, and fireball duels with three kits.
- New `/parkour`: the endless parkour, alone or as a race with `/parkour invite <player>`.
- Manhunt: joining takes you to a waiting area with hotbar items to start, vote for the runner or leave. Runners glow (`manhunt.runner-glowing`).

### Challenges, Skyblock and Land claim
- `/challenge` is one screen: tick a challenge or two, pick the world, press Start, or Stop while it runs. Start says what is missing. Challenges begin without a countdown, and the setting `twists.swap-countdown` is gone.
- Hide among the sheep is on that screen too.
- New challenges: Crumbling floor, Never stop moving, Midas touch and Shuffled pockets.
- Faction mode is now called Land claim, with `/landclaim`. `/faction` still works.
- New `/skyblock` for One Block and Skyblock: choose one or both, and switch any time.

### Lobby and worlds
- Lobby figures stand on the floor, on a red mark with a pale rim. The village is built again once; a copy of the old one is kept.
- A figure is only there while its mode is switched on. Skyblock and One Block share one figure, and Factions is shown as "Land claim".
- Seasonal decorations (`hub.season`), and Speed III and Jump Boost III in the lobby (`hub.speed`, `hub.jump`).
- `/hub mob <figure> <mob>` chooses the mob of a figure.
- Shop and Orders figures at the spawn of each world while those are switched on (`/worlds setspawn`, `/worlds figure`).
- `/worlds add <mode>` makes another world of a mode, and its figure opens a menu to choose. `/worlds transfer` moves a player's items between them.

### Discord and launcher
- Discord: the setup asks which Discord server to build and whether to start fresh; with several servers none is chosen for you.
- Discord: a channel is no longer taken for another one because of a shared word.
- Discord: built servers have a #cubora channel with links; it is put back if deleted.
- Discord: chat lines no longer say which world they came from (the setting is gone).
- Discord: the "Account linked" message is short and shows only the head.
- Launcher: Discord shows "Playing Cubora" while the launcher is open.

### Added
- Password login: players are blind until they have registered or logged in (`login.blindness`).

### Fixed
- The game no longer loads two worlds in a row at every join: players come in at the lobby itself instead of being brought there a moment later.
- Own sounds are loaded before a player is in the world, so the game does not stand still after joining (recent Minecraft versions; older ones get them after joining).
- Security: a reminder or another text written by a member can no longer make the Discord bot ping everyone or a role.

### Launcher and phone app
- **A shorter setup.** One world or several, chosen with small tiles. Then server basics with simple ticks, a step for the Nether, the End and gear (they can open on a later day), and a step for money, kits and the other basics.
- **A cleaner Home page:** console with a command line, the addresses side by side, the phone QR code right there, and the numbers only once the server is ready.
- A button that walks through every page, a favourite colour, and a QR code button on the Phone control page.
- Removing a server stops it and ends sharing by itself. Inviting somebody asks you to check the address.
- Clearer steps for playit.gg, and Discord's page opens by itself when you set up a bot.
- The Android app hides the phone's navigation buttons.

## [1.0.0-beta.8] - 2026-12-26

Fixes for sharing and sign-in, new challenges, and clearer setup. Still a **beta**: keep backups.

### Updating from beta 7
- Let the launcher update itself on the Launcher page. Then update the server's plugin on the Updates page, with the server off.
- AutoMod now checks messages on servers that never switched this, so it can start removing them.
- On a server without Microsoft accounts, an operator without a password loses op when first registering. Give it back from the launcher's console with `op <name>`.

### Added
- New server: choose the main world (Survival, One Block, Manhunt, a Challenge and more), name it, turn everything on with one button, and choose the language players read.
- New challenges: Drops x100, Super luck, Start gift, Random item, Item hunt, Faster, Levels are hearts, One breaks them all, The world copies you, Bigger every minute, Crafted things explode, Random block gone and Mobs double.
- Keep inventory is asked in the setup, stands on top of the Features and Worlds pages, and has `/keepinventory`. New worlds take it over, also Skyblock and One Block.
- The Nether and the End can be closed, for the server or one world (`/nether`, `/end`).
- Gear that unlocks by day (`/unlocks`), off at first.
- `/settingvote` on Discord: members vote on keep inventory, the Nether, the End, PvP or gear by day.
- Skins on servers without a Microsoft account: players get the skin of the account with their name.
- Old combat without the attack cooldown, for the whole server or per world.
- One Block asks whether everyone shares one island or each player gets their own.
- The tab list can show only the players of your own world.
- "Get an address" and "Get a Bedrock address" buttons with the exact steps at playit.gg.
- "Control from your phone" on the Home page shows the QR code in one click.
- After building the Discord server, the launcher asks whether to delete or keep leftover channels, and the bot posts that the server is ready, with a feedback link.
- The bot shows "Playing Minecraft with Cubora" and the player count.
- "Support Cubora" on the Launcher page, and "Things you can try" pointing to the fun features.

### Changed
- "Chaos Modes" are now called "Challenges". They wait until someone starts them, explain themselves and begin in the morning. Several were reworked to be fairer.
- Password login uses `/register <password>` once and `/login <password>` after that.
- A newly made server starts by itself. The desktop widget is on by default on Windows.
- Home shows the IP and the Bedrock address with its port at the top, and the last five lines of the console. The widget shows the addresses too.
- Home and Share show that the world of a shared server is uploaded when you stop. The Share page and the invitation say step by step what your friend does.
- Discord: fewer channels, with greetings, joins and the server IP in general. Joins, deaths and advancements are coloured cards, chat lines say which world they came from, and notices are no longer silent. The Owner role is red.
- `/giveaway` is simpler, with `/giveaway help`.
- New plot worlds have bigger, adjustable plots, a narrower road, low walls and lamps. The lobby and the plots stay in daylight. The lobby is tidier.
- Downloads show how much has arrived and the time left. The tour is shorter, and deleting a server is clearer.
- The phone app uses the launcher's theme.

### Fixed
- Sharing a server on Google Drive could stop part way and never go on.
- Falling off a Skyblock or One Block island brings you back before the void hurts.
- AutoMod did nothing out of the box. It now starts with a word list. Staff are told why their message stayed, and can be checked too.
- When Discord asks the launcher to wait, it counts down and tries again by itself.

## [1.0.0-beta.7] - 2026-12-25

Take turns running the same server with friends, now with a Google sign-in. Still a **beta**: keep backups.

### Updating from beta 6
- Let the launcher update itself on the Launcher page. Your servers stay as they are.

### Added
- **Share with Google:** on the Share page, sign in once and invite a friend by email. The newest world then comes before a start and goes back after a stop by itself, on both computers. Cubora sees only the files it made or that you chose for it in your Google Drive.
- A small website with the privacy policy and terms: https://ruitdev.github.io/cubora/

## [1.0.0-beta.6] - 2026-12-25

Everything from the first long try of beta 5: an easier setup, joining that works the first time, and a better lobby and Discord bot. Still a **beta**: keep backups.

### Updating from beta 5
- Let the launcher update itself on the Launcher page, or download it once more and run it over the old one.
- A server you already have gets the new Cubora on the Updates page of the launcher, while the server is off. Make a backup first.

### Added
- Launcher: **a tour** of the pages, with Back, Next and Skip. It continues where you stopped and can be started again on the Launcher page.
- Setup: a **Server basics** step with Microsoft accounts, password login, phones and consoles, and how much memory the server gets, with an estimate of how many players that is enough for.
- Setup: plain survival can be **Normal, Hardcore or Lifesteal**, and changed later. **Bring your own world**, also later under Add a world. **All on** and **All off** for features.
- Home shows the last console lines and **how to join**: address, version, phones and consoles, and `localhost`, each with a copy button.
- **Remove a server from the list** and bring it back later, or **delete it** with its files, after showing its size and asking you to type `delete`.
- A message when players can join, and the time left for downloads and starts. The launcher can keep running in the tray.
- Sounds: **Record and play** says something to everyone on the server at once.
- Developer page: problem report without secrets, restart, versions, add a plugin, links for addons.
- Lobby: **launch pads**, speed 0 to 3, and figures for up to 16 game modes that appear by themselves.
- Skyblock: `/skillissue` gives lava, ice and a sapling when a generator went wrong. Settings for visitors and an ore generator.
- One Block: an own block for each player or one together. Manhunt: a time limit.
- Discord: a **console channel** (off, staff only or everyone; read only, addresses and passwords removed) and a live status message.
- Tickets open with a form. A player report asks for the name, the reason and proof.
- The one who makes the server gets an [Owner] rank where ranks are on (`groups.owner`).
- The Android app can look for an update.
- A translation can be **one file**, see docs/TRANSLATING.md.

### Changed
- The menu's groups start closed and slide open. The Discord bot is under Game.
- The Discord bot guide follows the pages of Discord, warns about the token, and the launcher makes the invite link.
- The Discord log is short, plain lines. Deletions and operator changes are red. Online, offline, join and leave messages are silent.
- The side panel has its own title, colour and lines, and shows no money in the lobby.
- Death Swap starts with `/twist start` or its button, counts down and needs two players.
- Explosions are off in creative worlds and plots until you switch them on.
- Servers share one address for friends. Paper is downloaded once for all servers.
- Share: shows who has the server and when it was last saved. Worlds are also saved while you play and after a crash, and if two people played separately you choose which world stays.

### Fixed
- The first join no longer throws players out: they are asked to wait until the worlds are built, and then arrive in the lobby.
- The address for friends no longer stays at "being made", also after it was deleted on playit.gg. A full playit.gg account is explained and can be cleared.
- Phones and consoles no longer jumps back to off while it downloads, and can be switched while the server runs.
- One Block no longer drops you into the void. Falling brings you back.
- "Open in the app" on a phone without the app downloads it instead of saying "item not found".
- A new server with the same bot takes over the Discord server that Cubora built before, and its status no longer stays offline.
- Players' heads show the skin of their name, also without Microsoft accounts.
- The Sounds page no longer breaks when players are online.

## [1.0.0-beta.5] - 2026-12-25

Your phone becomes the remote for your server. Still a **beta**: keep backups. [Everything Cubora can do](https://github.com/RuitDev/cubora#what-is-in-it) is on the front page.

### Updating from beta 4
- Download the launcher once more and run it over the old one, or let the launcher update itself on the Launcher page. Your servers stay as they are.

### Added
- Launcher: **phone control.** Under Server, Phone control, scan a code with an Android phone or an iPhone and it becomes a remote for your servers: start and stop, players, time, weather and rules, backups, Manhunt, and nearly every setting of the launcher. The server keeps running on the computer. Off until you switch it on.
- **From anywhere:** a second switch makes it work outside your home too, without an account or router settings. It goes through Cloudflare and ntfy.sh, and everything is locked between the phone and your computer.
- **Invite a friend to help:** a link that works once, for one server. You choose whether they can only help (start, stop, players, world, backup) or do everything.
- **Performance on the phone:** speed, processor, memory and players over the last two hours, and what each world costs.
- **Your own actions** on the phone: a name, a picture and up to ten things that happen one after the other. A restart with warnings, closing with warnings and clearing dropped items are there from the start.
- An **Android app** (`Cubora-Phone.apk`) for those who like one better than the page. On an iPhone, add the page to the home screen.
- See docs/LAUNCHER.md#phone-control.

## [1.0.0-beta.4] - 2026-12-24

Everything from the first tries of beta 3. Still a **beta**.

### Updating from beta 3
- **Back up your server first** (Backups page in the launcher). This version changes the database, so going back to beta 3 needs that backup.
- Download the launcher in full once more. From the next version on it can update itself and fetch only what changed.

### Added
- **Translate everything:** the launcher, the game and the Discord bot can each be translated. Every language is a folder in `translations/`, see docs/TRANSLATING.md.
- The launcher asks for your language at the first start and has a language list on the Launcher page.
- New setting `language.discord` for the language of the bot.
- The partial German, Spanish and French texts were removed. Cubora ships in English until complete translations arrive.
- **On-screen panel:** a small panel at the side of the screen under the name Cubora. You choose what is on it: name, rank, money, world, players online, ping. `/panel` hides it for one player.
- **Combat log protection:** leaving in the middle of a fight counts as dying, and nobody can teleport out of one.
- **Workstations by command:** `/craft`, `/anvil`, `/smithing`, `/stonecutter`, `/loom`, `/cartography`, `/grindstone`.
- Plot worlds made from now on have wider, paved paths with lamps.
- Launcher setup: pick any game modes, also without Survival; Factions is a world of its own; moderation is asked about; a walk through all settings is offered at the end.
- Launcher setup: it guesses how many players your computer can manage. Any higher number is allowed, with a warning.
- Launcher setup: Minecraft versions Paper has not finished show crossed out, free rewards have a group of their own, and the Discord step says what the bot is for and how to invite it.
- "Challenges" are now called **Chaos Modes**.
- Locked channels at the top show the address, the version, and how many are playing or **Offline**. Discord allows few renames, so the number changes at most every 10 minutes.
- The bot answers when someone asks for the IP or the version. It can be switched off per Discord server.
- First messages in the support and staff channels.
- Launcher: **phones and Windows (Bedrock edition) can join.** One switch under How friends join installs Geyser and Floodgate. On the same Wi-Fi that is all; from elsewhere you copy your settings from playit.gg once. Consoles can not type a server address and are not covered yet.
- Launcher: **updates without the full download.** On Windows and Linux the launcher can update itself and fetch only what changed. This works from the next version on.
- Launcher: the home page lists what is worth doing now, **Add a world** asks what should be in it (for example survival with Lifesteal hearts), and the Plugins page starts with adding your own.
- Launcher: each world's settings are split into tabs, "Take off the server" is now **Close this world**, tabs stand out more, and the Developer page is always there.
- Launcher: **let a friend run your server with just their email address.** They sign in with Google, choose the server, and press Start; the newest world travels by itself. It appears once the project is registered at Google.

### Changed
- Discord server: headings look like `-= SUPPORT =-`; the chat category is **Social** with an **announcements** channel that only the owner and admins write in; voice rooms are **Voice I, II, III**; there is no screenshots or coordinates channel any more. A server built before keeps its channels where they are.
- The bot's question after joining now points to the launcher.
- Tickets and their buttons look clearer, and building again puts the ticket buttons back if the channel has none.
- "Funny twists" are now **Chaos Modes**, with new ones: only one letter, say it and it's gone, the lava rises, grow as you mine. Swapped places is now Death swap with points. Whoever comes into an empty Chaos Modes world is asked what to play. Tiny players is one mode with a choice of legs.
- Removed: rising gravity, exploding mobs, surprise in the block, big and small mobs.
- New world kind **One Block** (module `oneblock`).
- Own sounds: choose the microphone, hear the sound in the game first, and `/sounds record` brings up the launcher's recording page on the host's computer.
- **Backpacks are now a double ender chest:** `/enderchest`, or a click on an ender chest block, opens the ender chest with 27 more slots. What was in a backpack is in the lower half; what a big backpack held beyond that is on `/enderchest 2`. Operators still use `/enderchest <player>`.
- **Clans are called Teams:** `/team` (`/clan` still works). Nothing is lost. Minecraft's own `/team add`, `modify` and so on keep working for operators.
- Closing a world moves its players out and keeps everyone away. The server's first world can be closed too, once another one is open.
- Going to the lobby from a creative, plot or Skyblock world no longer makes you wait.
- In the lobby, spawn protection no longer adds its own message on top of the lobby's protection.
- New hardcore, creative and plot worlds start without daily quests and crates, as they already did without kits and daily rewards.

## [1.0.0-beta.3] - 2026-12-24

Still a **beta**: keep backups.

This is what is new. [Everything Cubora can do](https://github.com/RuitDev/cubora#what-is-in-it) is on the front page.

### Updating from beta 1 or 2
- **With the launcher:** close it and run the new installer over the old one. At the next start your server gets the new plugin and everything moves along. A Discord bot token saved on Linux has to be entered once more.
- **At a hosting provider or on your own Paper server:** delete the plugin's old `.jar` file, then put `cubora.jar` in. [What moves and what to look at](https://github.com/RuitDev/cubora/blob/main/docs/UPGRADING.md#from-100-beta1-or-beta2).
- **If friends take turns** running the server, everyone needs the new launcher.

### 😂 Fun with friends
- **Mix challenges:** put several twists in one world, such as tiny players and a floor of lava. Tick them in `/twist` or on the launcher's Worlds page.
- **Two kinds of tiny:** small but quick, or with tiny legs that can't jump up a block.
- **Hide among the sheep** (`/sheep`): look like a sheep in a flock while a seeker looks for you.
- **Your own sounds, for each friend:** everyone can have their own ouch, death cry, munching and level cheer, in one world only if you like.
- **More pranks:** choose the sound or song, or let someone's things vanish for five seconds.

### 🌍 Worlds and lobby
- **A new arrival place in the lobby:** all figures stand in a half circle in front of you, with the endless parkour right there. New: a compass for the game modes, double jump and speed. An old village is built again; a copy stays in `plugins/Cubora/old-lobby`.
- **Start over:** a new map, or the same one untouched. The old map stays on the disk.
- **Bring your own spawn or lobby** from a `.schem` or `.nbt` file.
- **Spawn protection for each world,** and plain Minecraft for a survival world with one button.
- **Lifesteal and Hardcore can be on one server,** each in a world of its own.
- The player list shows who is in which game mode.
- In a new Skyblock world everyone starts on the same island. The Worlds page changes that.
- New Skyblock, hardcore, creative, plots and fun worlds start without the starter kit and the daily reward.

### 💬 Discord
- **Build your Discord server with a preview,** from the launcher, the game or `/setup`. The bot asks before it builds and deletes old channels only if you agree.
- **A new look:** channels are called `⨠「💬」general`, and choosing another style shows how it looks. Cozy Cottage, Royal Kingdom, Nether Fortress, Starlight End and Neon Arcade are gone.
- **More in every server:** memes, a tutorial, support, tickets with a button for each reason, a building voice room, and the ranks Moderator and VIP.
- **The address to join with is always visible,** and everyone gets a message when it changes.
- **Making a bot takes three steps,** and the launcher can change its name, pictures and settings, and write as the bot.
- The log no longer has every command and join, but making someone operator and the like.

### 🚀 Launcher
- **The home page is a dashboard:** players, speed, memory, processor, addresses, and what each world holds.
- **A clearer setup and a grouped menu:** Game, Friends and Server.
- **Password login** for servers with online mode off: everyone chooses a password at their first join. [How it works](https://github.com/RuitDev/cubora/blob/main/docs/LAUNCHER.md#online-mode-and-password-login).
- **When a port is taken,** Start offers to stop the other server or to use a free port.
- **Share and move is now Share,** simpler, and works while the server is on.
- **Three more themes:** ocean, nether, end.
- **The desktop widget stays above live wallpapers** on Windows, and shows lag and memory. The widget wallpapers of beta 2 are gone.

### 🛠️ Good for everyone
- **Everything has the new name:** the downloads, `cubora.jar`, `plugins/Cubora`, `/cubora`, `cubora.…` permissions, `%cubora_…%` placeholders and the plugin API.
- **New licence: AGPL, version 3 or later** (it was MIT). Whoever shares Cubora or a changed version of it, or lets others use a changed version over a network, gives the source code and keeps the credit. Beta 1 and 2 stay under MIT. See [NOTICE.md](https://github.com/RuitDev/cubora/blob/main/NOTICE.md).
- **Make your own addon:** [a short guide](https://github.com/RuitDev/cubora/blob/main/docs/ADDONS.md) and an example to copy.
- [Privacy](https://github.com/RuitDev/cubora/blob/main/docs/PRIVACY.md): what the app keeps, and who it talks to.

### Fixed
- A new server can be set up even when the Java download site (Adoptium) is down: the launcher then takes Java from Azul.
- Players no longer arrive in lava or water when a world's spawn is there.
- Player heads on Discord were often Steve.
- Whoever goes to another world leaves the line for a game, so its message goes away.
- A whitelist request is settled when the player gets in.

### Good to know
- The launcher is not signed, so Windows shows a warning. Press **More info**, then **Run anyway**.
- There is no Mac download yet.

## [1.0.0-beta.2] - 2026-12-24

The launcher is a lot bigger. Still a **beta**: keep backups.

### The short version
- **Friends join with one address.** Press **Get an address** in the launcher.
- **A new server is plain Minecraft**, and you add what you like. Or make several worlds with a lobby, and several servers.
- **Fun worlds and Manhunt:** tiny players, random drops, a floor of lava, or hunters against runners.
- **Your own sounds:** record an oink, and every pig on the server sounds like you.
- **A simpler Discord bot:** a new `/setup`, one shared chat, and the bot works again after a restart.
- **Share a setup or a whole server** with a friend, or take turns running it.

### Updating from beta 1
Close the launcher and run the new installer over the old one. Servers, worlds and settings stay where they are. If the Discord bot does not answer, give its role **Administrator** on Discord and restart the server.

### Good to know
- The launcher is not signed with a paid certificate, so Windows shows a warning. Press **More info**, then **Run anyway**.

### Changed
- The Discord bot is now invited with **Administrator**. Whoever has its token can do anything on that Discord server, so keep it secret.
- On Discord, `/link` is the one command for your account: `/account` and `/unlink` are now options of it. `/linkedrole` is hidden from members without Manage Server.
- The Discord library is updated to JDA 6.7.0, which handles the channels Discord has hidden from bots since 16 November 2026.
- The launcher no longer points to one hosting provider; it lists several.
- Discord `/setup` is new. It asks who the server is for, how many people there are and what you use, shows what it will build, and never deletes anything. Run it again whenever you want to change something. Everyone can see the screen, only an Administrator can press the buttons.
- General chat and Minecraft chat are now **one channel**. The bot finds yours, also when it is only called "chat", and you can pick another. Minecraft messages show the player's head and name; joins and deaths are small grey lines; a picture sent on Discord is a short `[picture]` in the game that opens on click.
- The five old Discord layouts are gone, and so is a layout saved with the old Customize screen. Channels that were already built stay.
- Launcher: a new server starts as **plain Minecraft** instead of a server style. In the setup you add groups of features, or single ones. The same groups are on the Features page.

### Added
- Launcher: a **Sounds** page. Play the sounds of the game yourself: record your oink and every pig on the server sounds like you. 47 sounds, up to ten recordings each, from the microphone or a file. Players get them when they join, through the same address as the game (module `sounds`). See [docs/SOUNDS.md](https://github.com/RuitDev/cubora/blob/main/docs/SOUNDS.md).
- Launcher: three themes (dark, fully black, light) and a **Developer mode** with a page of technical details, errors, folders and developer documents.
- Launcher: more game rule switches (PvP, mob spawning, fall damage, healing, respawn, phantoms, advancements), quick buttons on the home page and **Make operator** next to who is playing.
- Launcher: the memory slider suggests an amount for your number of players, based on [measurements](https://github.com/RuitDev/cubora/blob/main/docs/PERFORMANCE.md).
- Launcher: a **desktop widget** (off until you switch it on, on the Home page) with the server, players, memory and address, and widget wallpapers for Wallpaper Engine and Lively.
- **The same settings in the launcher, in Minecraft and on Discord.** All three change the same values, so it does not matter where you do it:
  - Launcher: the Features page has a **Your Discord** tab with the channels, roles, welcome, log, AutoMod, tickets and the rest of each Discord server. The page also reads everything again when you open it.
  - Minecraft: `/settings` is sorted into the launcher's categories, and also has the settings of each world and of your Discord. Texts are typed in chat, and only you see them.
  - Discord: the new `/settings` (module `discordsettings`) switches features and changes their settings, for the whole server or one world. It needs the admin server tier. Features that give rights or run commands can only be looked at there.
  - What each place can change is in [docs/SETTINGS.md](https://github.com/RuitDev/cubora/blob/main/docs/SETTINGS.md).
- Launcher: a **Starter kit** page. Add and remove items, choose whether new players get it, or copy exactly what an online player carries. It also has buttons to check the server for problems, write a support report and reload the settings files.
- Rarely used staff commands (`/settings`, `/setup`, `/backup` and others) are no longer suggested while typing. They work as before; `gameplay.short-command-list: false` suggests everything.
- **Troll commands** (module `troll`, off by default): `/troll <player> sound|song|lag|boom|ban|spin|chickens` for operators, with a menu. Nothing is damaged, given or taken, each prank has its own switch, and every use is in the audit log.
- **Set the starter kit in the game:** carry what new players should get and type `/kit set starter`. `/kit add`, `remove`, `show` and `join` work from the console too.
- `/sky` sets day, night or the weather, with a menu, for operators.
- Command suggestions no longer list every command a second time as `cubora:...`.
- A short guide to [shaders](https://github.com/RuitDev/cubora/blob/main/docs/SHADERS.md), which each player installs for themselves.
- Launcher: the Discord page now walks you through the bot step by step, sends a test message and asks whether it arrived, and changes the bot's name, profile picture and banner.
- A linked player's Discord rank shows in Minecraft: its name and colour above the head, in the TAB list and in chat (`ranksync.name-tags`).
- Linked OPs get a real Administrator role on Discord and lose it with their OP (`ranksync.op-admin`, only while `online-mode` is on).
- A drawn welcome picture with the member's avatar and name, in several styles or on your own background (`/welcome action:picture`).
- The Discord log also covers the game (joins, deaths, advancements, commands) and server changes such as roles and timeouts. Log messages are silent.
- `/incall` in Minecraft and a ♪ in the TAB list show who is in a Discord call; `/voice who` on Discord shows calls and who is playing.
- The chat bridge connects several Discord servers, one channel in each, and repeats what is said in one in the others.
- `/bridge` shows how long the last Minecraft message took to reach Discord. Discord messages are relayed before anything else is done with them.
- A brand new, empty Discord server is built by the bot as soon as it joins. Switch it off with `setup.auto-build: false`.
- Seven Discord themes: Cubora Classic, Cozy Cottage, Royal Kingdom, Nether Fortress, Starlight End, Neon Arcade and Clean. A theme is one file, so you can [make your own](https://github.com/RuitDev/cubora/blob/main/docs/DISCORD_THEMES.md).
- `bridge.player-heads` in `config.yml` switches the player heads in Discord chat off.
- **Several worlds on one server**, with the new module `worlds` (off by default): `/worlds create` makes survival, Lifesteal, hardcore, creative, plots and Skyblock worlds, and the lobby is built with the first one.
- Features can be switched per world, so money can be off in Skyblock while profiles work everywhere. Each world has its own rules (PvP, difficulty, always day and more), items, ender chest, XP and bed. See [docs/WORLDS.md](https://github.com/RuitDev/cubora/blob/main/docs/WORLDS.md).
- Launcher: a **Plugins page**. Drag a plugin file onto it or search Modrinth; it warns about a wrong version, a mod or a missing plugin, and switches plugins off or removes them.
- Launcher: the home page shows speed (TPS), memory, processor, the last backup and the Discord bot.
- Launcher: more server settings, in groups (hardcore, flying, spawn protection, idle kick and others).
- Launcher: your own **resource pack** from a download link, optional or required.
- Launcher: an optional switch that updates Minecraft by itself at a start, after a backup. Off unless you switch it on.
- Launcher: **several servers**. With one it opens at once, with more you choose, and they can run at the same time.
- Launcher: **bring in a server you already have**. It copies the worlds, plugins and settings, and recognises the Minecraft version.
- Launcher: the setup asks for **one world or several**. Several worlds come with game modes and a lobby, and minigames if you want.
- Launcher: a **Worlds** page with buttons for time, weather and rules such as "always day", for each world, and which features work there. Worlds can be added, renamed and taken off.
- Launcher: **one address for your friends**. Press Get an address, approve the computer once on playit.gg, and copy the address from the Home page. No router settings, no plugin to install, and it stays the same.
- Launcher: **share your setup** as a code or a file, so that a friend makes the same server: features, worlds, their rules and settings. The bot token, players and buildings are never in it.
- Launcher: **run one server in turns with friends**. When you are away, a friend goes on with the same world. It lives in a folder you share (Google Drive, OneDrive, Dropbox, Syncthing), and only one computer can run it at a time.
- Launcher: **move a whole server** as one file between computers and hosting providers. It also brings in a `.zip` or `.tar.gz` you downloaded from a provider.
- The profile `vanilla` (`/profiles`) switches every extra off.
- Launcher: the **Players** page shows faces, and a "may join" switch for everyone the server knows.
- **Fun worlds**, with the new module `twists`: `/worlds create fun` makes a survival world with a funny twist, chosen by you or drawn by chance. There are 13, such as players ten times smaller or bigger, random drops, full stacks, a floor of lava, one shared health bar and exploding mobs. `/twist` changes it, and any world can have one, also on the launcher's Worlds page. See [docs/TWISTS.md](https://github.com/RuitDev/cubora/blob/main/docs/TWISTS.md).
- **Manhunt**, with the new module `manhunt`: `/worlds create manhunt`, then `/manhunt`. Runners are chosen or drawn, hunters get a compass that points at them, and every round has a new map.

### Fixed
- **The Discord bot was online but did nothing after a restart.** This happened in 1.0.0-beta.1 when the Discord server had a voice channel the bot may not see.
- After a restart the bot knows all members of the Discord server again. Before, a giveaway could end with "Nobody entered", an accepted application gave no role, and a closed ticket asked for no rating, until the person wrote something.
- `/help` on Discord shows the list again when a category has more than 25 commands.
- Launcher: a wrong Minecraft name is pointed out at the field, not only when you press Install.

## [1.0.0-beta.1] - 2026-12-23

The first release. It is a **beta**: try it on a new server or a copy, and keep backups.

### What you get
- **The plugin** for Paper 1.20.1 and newer, with more than 100 features that you switch on and off one by one, and a Discord bot inside it.
- **The launcher** for Windows, macOS and Linux. It sets up a server on your own computer: Java, Paper, the plugin and, if you want, your Discord bot.
- **Ready-made server types:** Friends SMP, Creator SMP, Lifesteal, Survival, Hardcore, Creative, Factions, Skyblock, Prison, Minigames, Events and Roleplay.
- **A hub village** with figures that take players to the game modes, and an endless parkour.
- Homes, shops, auctions, jobs, quests, clans, duels, team games, claims, moderation, backups, permission groups, automations, and connections to Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser.

### Good to know
- The launcher is not signed with a paid certificate, so Windows and macOS show a warning. The [launcher guide](https://github.com/RuitDev/cubora/blob/main/docs/LAUNCHER.md) says what to do.
