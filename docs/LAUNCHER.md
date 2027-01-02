# Cubora Launcher

An app for Windows, macOS and Linux that sets up Minecraft servers with Cubora and its Discord bot on your own computer. You don't need to know anything about servers.

If your server is at a hosting provider, you don't need the launcher, only the plugin: see [INSTALL.md](../INSTALL.md).

## What you need

- 64-bit Windows 10 or newer, macOS, or Linux
- 8 GB of memory, better 16 GB if you play on the same computer
- About 2 GB of free disk space, more as the world grows
- Minecraft: Java Edition for everyone who joins

## Install it

The app is not signed with a paid certificate, so Windows and macOS warn about it. Only go on if you downloaded it from this repository; `launcher-checksums.txt` beside the download has the checksums.

- **Windows:** open the `.exe` you downloaded. At "Windows protected your PC" press **More info**, then **Run anyway**. No such button? See [Smart App Control](#if-smart-app-control-blocks-it).
- **macOS:** open the `.dmg` (`arm64` for Apple chips, `x64` for Intel) and drag the app to Applications. If macOS refuses to open it, go to System Settings, Privacy & Security, and press **Open Anyway**.
- **Ubuntu, Debian, Mint:** open the `.deb` you downloaded, or use `sudo apt install ./` and its name.
- **Other Linux:** make the `.AppImage` executable and open it.

### If Smart App Control blocks it

Some Windows 11 computers have **Smart App Control**. It blocks Cubora completely, and there is no **Run anyway**.

**Why:** it stops programs that Microsoft does not know well and that have no digital signature. A signature shows who made a file and that nobody changed it. Cubora does not have one yet. Windows has [no way to allow just one app](https://support.microsoft.com/windows/smart-app-control-faq-285ea03d-fa88-4d56-882e-6698afdb7003).

You have two choices:

- **Leave it on.** This is the safer choice, but this version then does not run on your PC. There is no signed version yet.
- **Turn Smart App Control off for now.** Before you do, know that:
  - It protects your **whole PC**, not only from Cubora. While it is off, other unknown programs are not stopped by it either. Microsoft Defender goes on working.
  - It has to stay off as long as you use this version, not only while you install it.
  - **You may not be able to turn it back on.** With recent Windows 11 updates you can, in the same place. On an older Windows 11 only a reset or a new installation of Windows brings it back, so install all Windows updates first.

To turn it off: open **Windows Security**, then **App & browser control**, **Smart App Control settings**, and choose **Off**. Then open the `.exe` again. When you stop using this version, or there is a signed one, turn it back on there.

On a school or work computer, ask whoever looks after it.

## Set up a server

1. Choose **Run on my PC**.
2. Choose the kind of server:
   - **Vanilla:** normal Minecraft. The next page has small extras such as `/home`, `/tpa`, `/trade` and friends, each with its own switch. With all of them off it is pure Minecraft.
   - **Cubora:** all the game modes, menus and features of Cubora.
   - **Mods:** a modpack from Modrinth in one click, or your own Fabric, NeoForge or Forge mods. **Most Cubora features do not work there**, see [Servers with mods](#servers-with-mods).
3. With **Cubora**, choose **One world**, or **Several worlds** with a lobby where players choose. Then press a category (Survival, Skyblock, Creative, Games) and the modes you want in it. **Your own mode** starts from one of them and adds challenges and features.
4. **Server basics:** who can join, phones and consoles, keep inventory, moderation and the difficulty.
5. With **Cubora**, **Customize survival:** whether the Nether, the End and each gear is open, opens on a later day or stays locked, and the extras, such as homes, a shop or land claims. Everything can be changed later.
6. Make a Discord bot, or skip it. Once the bot is invited, one button builds the whole Discord server.
7. Enter a name for the server, the Minecraft version and your Minecraft name (you become the operator), accept the Minecraft EULA and press **Install**. The server starts by itself. Folder, memory and seed are under **More options**.

Extra worlds are made at the first start, which then takes some minutes.

**The Owner rank:** with **Ranks** switched on (the `groups` feature), the player who runs the server is shown as `[Owner]` in the player list and in chat. It only shows who you are; what you may do comes from being operator. The server knows you by `/settings set groups.owner <your name>`, which you can also type yourself in the console, without the `/`. `/group take <name> owner` takes it away again.

The menu has **Home** on top, then three parts that fold open and closed: **Game** (Worlds, Features, Plugins, Own sounds, Discord bot), **Friends** (Players, How friends join, Share) and **Server** (Console, Files, Problems and lag, History, Backups, Server settings with the updates, Phone control). The starter kit opens from the Features page.

While players are on, **What each world costs** on the Worlds page shows for every world the players, loaded chunks, creatures and items, and who has the most around them. The percentages are an estimate, as Minecraft does not measure worlds or players.

After the setup, the **Players** page decides who may join and who is an operator. **Features** and **Server settings** count for the whole server. The **Worlds** page has what belongs to one world: time, weather, rules and which features work there. You also add worlds there, and **Start over** gives a world a new map, by chance or from a seed you paste. The old map stays on your disk.

### Servers with mods

A server with mods runs Fabric, NeoForge or Forge in place of Paper, and Cubora is a Paper plugin. So **most Cubora features do not work there**: no game modes, menus, shops or ranks, no password login, and phones and consoles can't join. The launcher still starts and stops it, makes backups, gives you an address for friends and looks after the players and settings.

- **A ready modpack:** search modrinth.com in the setup and press **Take it**, or open a `.mrpack` file. The launcher installs the right loader, the Minecraft version and every mod the server needs, and leaves out those that only work in a player's own game. Packs from CurseForge can't be used.
- **My own mods:** choose what they are made for and the Minecraft version. Add `.jar` files in the setup or on the **Mods** page, or find them on Modrinth, together with what they need.
- The loader and the Minecraft version can't be changed later, and a pack is not updated by itself.
- It works from Minecraft 1.20.1 on (NeoForge from 1.20.2), wherever the loader has a version.

**Friends get the same mods.** They add the address of the server on the **Play** page of their own launcher while it is on, and press **Get the mods**. Their Minecraft launcher then has a new entry with the mods, the settings of the pack and the server in its list; the Minecraft they had stays as it is. When you change the mods and restart, their launcher fetches the change by itself. The list travels inside the picture of the server (`server-icon.png`), in colours too close for the eye, so nothing has to be hosted. Mods that are not on Modrinth can't come this way: the Mods page names them, and **Save them as one file** makes a `.mrpack` with everything, which also opens in Modrinth App and Prism Launcher.

**The Discord bot** of a server with mods is a small one. It joins the chat of the game with one channel, tells who joins, leaves, dies or gets an advancement, and knows `/online`, `/server`, `/start`, `/stop`, `/restart`, `/allow`, `/disallow`, `/kick`, `/ban`, `/unban` and `/console` (administrators only). It has no tickets, welcome, moderation or linked accounts, and does not build the Discord server. It runs in the launcher, so it is offline while the launcher is closed or when the server runs at a hosting provider. It needs a bot of its own, not one that another server of yours uses.

**Small extras in the chat:** players write `!home`, `!sethome`, `!spawn`, `!tpa <name>`, `!tpaccept`, `!back` or `!help`, and operators `!setspawn`. The Mods page has a switch for them.

On the same computer you join with the address `localhost`.

## Let friends join

Press **Get an address** on the Home page. It comes from [playit.gg](https://playit.gg), a free service that carries the connection. The first time, your browser opens a page there:

1. Press **Create account**, or **Sign in** if you have one. Any email address of yours works, and a new password with at least 8 characters. It does not have to be the address you use for Minecraft, Discord or Google.
2. Press **Continue**, then **Add Agent**. The agent is this computer.
3. Go back to the launcher. Whatever playit.gg shows after that, you do not need it.

Then the address is on the Home page under **How to join**. Press it to copy it, and send it to your friends. They choose Multiplayer, Add Server in Minecraft and paste it.

- You sign in only once. The address stays the same, and another server gets its own with one click.
- It works while the server is on. You need no router settings, and your friends do not see your home address.
- Only people you allow on the Players page can join, unless you switched that off.
- **How friends join** has the switch to close the server to the internet again, and the ways without playit.gg: on the same Wi-Fi, or through your router.
- playit.gg belongs to someone else and has its own terms. As a guest there you can lose the address, so make it an account.

## Web map

Switch on **Web map** on the **Home** page and restart the server. A link appears there: whoever opens it sees your world as a map, with where the players are. It is off by default.

- The map is drawn by [BlueMap](https://modrinth.com/plugin/bluemap), which downloads Minecraft's textures from Mojang (their EULA applies). Drawing takes some processor time and disk space.
- The link goes through a Cloudflare quick tunnel: free, no account, no domain, no router settings. It is **a new link after every start**.
- A world that you add later may not show up on the map by itself.
- It needs a Paper server, so it is not there on a server with mods.

## Only playing

You don't need a server for this. **I just want to play** on the first page, or **Play** in the menu:

- **Servers I play on:** add the address of any Java server. You see who is on before you start Minecraft. With **Tell me when somebody comes on** you get a message when a server goes from nobody to somebody, while the launcher is open (it can stay in the tray). Some servers hide who plays; then you see only how many.
- **Put it into Minecraft** adds the server to the list under Multiplayer. The list from before stays beside it as `servers.dat.before-cubora`.
- **Invite a friend** copies a link that opens on any phone or computer and shows who is on and how to join. The owner of a server has the same on the **Invite friends** page.
- **The same list on your phone** shows a code to scan. The phone asks [mcstatus.io](https://mcstatus.io) how the servers are, so this computer can be off.
- **My singleplayer worlds:** **Save a copy** makes a zip in `Documents/Cubora world backups`, **Bring a copy back** puts one beside your worlds and replaces nothing, and **Play it with friends** starts a new server with a copy of the world. Leave the world in Minecraft first.

## Look at a server, and ask to help run it

**Your servers**, **Look at a server**: type the address of any Minecraft server. You see what every player can see: its name, version, how many play and the ping from your computer.

Does a friend run it with Cubora, and do you help? Enter your name and press **Request access**.

1. The owner gets a message, and your request on their **Players** page. Both of you see the same eight digits: **compare them in a call or a chat**, so that it is really you.
2. The owner chooses: **Refuse**, **Let them help** (start, stop, players, world, backup) or **Everything**, which also means commands and plugins.
3. After a yes, **Open** appears beside the server in your launcher. It is the same as an [invited phone](#inviting-a-friend): the owner takes it back under **Phone control**, and their launcher has to be open.

Asking gives nothing, and before a yes nobody sees more than any player. The answer is locked for the launcher that asked. The owner can switch requests off on the Players page. To let someone run the server on *their* computer, use [Share](#share).

## Invite friends

**Invite friends** on Home opens the page with everything for friends. **Copy the invitation** gives a text with a link that opens on any phone or computer, shows who is on and how to join.

| Right | What it allows |
| --- | --- |
| Only play | Joining, nothing else. |
| Start and stop | Switching the server on and off. |
| Help | Also kicking, the world and backups. |
| Everything | Nearly all that you can do, also commands and plugins. |

The server stays on your computer, and the launcher there checks every press. You can change a right or take it away on the same page. Letting a friend run the server on their own computer is something else, see [Share](#share).

## Phones and consoles (Bedrock)

The phone does not need the same version as the server: Geyser and ViaVersion translate. Geyser has to know the phone's version, so the launcher looks for a newer one when the server starts, at most every six hours. If a phone was turned away, Home says so.

Minecraft on phones, tablets, Windows ("Bedrock edition") and consoles is another program than Java edition. Press **Get a Bedrock address** on the Home page, or switch **Phones and consoles** on under **How friends join**. The launcher installs [Geyser and Floodgate](https://geysermc.org), which let those players in without a Java account.

- **Same Wi-Fi:** they add a server with this computer's address and port `19132`.
- **From elsewhere:** first get an address as above. Then, once: on playit.gg open the address of type **Minecraft Bedrock (NetherNet)**, press **Configuration help**, choose **Geyser**, then **Copy**. The launcher shows this one step at a time and notices by itself that you copied it. They then use that address with port `19132`.
- **Who may join:** with "only people I allow" on, add them on the Players page with a dot before their Xbox name, like `.Steve`, and start the server.
- **Password login:** they are asked for a password like everyone. With `login.everyone` off their Xbox account is enough.

**What does not work**

- **Xbox, PlayStation, Switch:** Minecraft there has no Add Server button. Ways around it exist (a second Microsoft account that invites them as a friend, or changing the console's network settings), but the launcher sets up neither.
- Recorded game sounds are a Java resource pack; Bedrock players hear the usual ones.
- playit.gg calls its NetherNet addresses experimental.

## Online mode and password login

Under **Server settings**, **Accounts and passwords**, you can switch online mode off. Minecraft then no longer checks who somebody is, so anyone can join under anyone's name. The launcher says so and offers **password login**:

- At the first join a player types `/register <password>`, and `/login <password>` at each later join, in the lobby or, on a server with one world, right there. Until then they can't move, use anything or type other commands, and see only darkness (`login.blindness`). Nobody else sees what they type.
- **Operators register like everyone, but their rights wait**, or a stranger could take their name first and run the server. Make them an operator again on the **Players** page (or `op <player>` in the console) once you know it is them.
- **Forgotten?** On the **Players** page press **Password code** while the server is on. The player types `/login <code>` and then `/register <new password>`. A code works once, for an hour. In the console it is `/password code <player>`.
- Everyone else can choose a password for a name that has none yet, also for the name of a friend who played before. If you don't want that, switch on `login.code-for-known` under Features, Password login.
- With `/password` players change their password.
- With online mode on, password login asks at every join too. Switch `login.everyone` off if a checked Microsoft account is enough for you.
- Who played here while accounts were checked keeps their things, rights and place on the list, as long as password login is on. If you later switch online mode on again, those who first joined without it start from the beginning.
- After five wrong passwords the name has to wait, from one minute up to 15.

**What it protects, and what it doesn't.** Passwords are only saved in a scrambled form (a salted PBKDF2 hash) that can't be turned back. They are not written to the console, the log or Discord. But the scrambled form is part of the server, so when you [share the server](#share) it is on the computer of every friend who runs it, and in every copy and backup. They could guess short passwords with it, give anyone a new password, or change the server so that it writes down what is typed. So only share it with people you trust, and use a password that you use nowhere else.

## Bring in a server you have

Choose **Move my server here** and say where it is now. The page shows what to do there first.

- **Aternos:** stop the server, open **Worlds** there and press **Download**. Choose the `.zip` here. Aternos gives you the world, not the plugins, so it becomes the first world of a new server.
- **Another hosting provider:** a backup or archive of the whole server as `.zip` or `.tar.gz`.
- **This computer:** the folder of the server, the one with the file `server.properties` in it.
- **A singleplayer world:** choose it from the list.

With only a world, look at **Only Microsoft accounts can join** in the setup: the launcher sets it the way the world was played, because the items of the players hang on it. For a whole server:

- You get a copy with the worlds, plugins, players and settings. The old folder is not changed.
- The launcher finds out the Minecraft version and stays on it unless you choose a newer one. Worlds can't go back to an older version.
- Cubora is added with every extra switched off, so the server plays as before. If it had Cubora already, its settings stay.
- The copy uses the normal port 25565, not the address a hosting provider gave it.
- Mods for Fabric or Forge don't run on Paper. The launcher warns you when it finds some.

## Share

**Only share a server with people you trust completely.** Whoever runs it has all of its files, and no program can limit what they do with them. **Friends bring back only the world** limits what comes back to your computer: worlds and what plugins saved are taken over; operators, who may join, plugin files, their `config.yml` and server settings are not. It is on for whoever shares a server, and each computer has its own switch. Money, ranks and items are part of what was saved, so they do come along.

If Google Drive, OneDrive or Dropbox is installed, **Put it in my …** makes the folder there for you. Then share that folder with your friend in that app.

This page gives the open server to others, in three ways.

**Let a friend run it too.** You and your friends run the same server and world, whoever is at the computer.

1. Enter the email address of your friend's Google account and press **Invite**. The first time, your browser asks you to sign in with Google. The server may stay on meanwhile.
2. Google sends your friend an email. They install the launcher, choose **Something from a friend**, **Join with Google**, sign in with that address and choose the server on the page of Google. The Share page shows these steps too, with a button to copy them for your friend.
3. From then on both of you just press **Start**. The newest world comes and goes by itself.

- Only one computer runs the server at a time. The launcher fetches the newest world before a start and uploads yours after a stop, by itself, also when you close the launcher. The Home and Share pages show how far it is. Leave the computer on until it is done; with a slow connection a large world takes a while.
- While a friend runs it, you see who, and the address to join at if they have one from **Get an address**. The address belongs to a computer, so it changes with whoever runs the server.
- If a computer goes off without giving the world back, the others can go on after 15 minutes, with the last world that was shared. The world is also saved for the others every 30 minutes while someone plays.
- If two computers did run it at once, the launcher notices. Nobody's world is overwritten: you choose which one stays, and the other is kept.
- Only do this with people you trust. Whoever runs the server has all of its files. The bot token does not travel, so the bot is online while you run the server.
- The world is one file in the Google Drive of the one who invited. It holds the two newest worlds, so it needs room for both.

**Without Google sign-in** the same works through a folder that Google Drive, OneDrive, Dropbox or Syncthing keeps the same on both computers. Share an empty folder there with your friends, let them edit it, and choose it on the Share page; they choose it under **Something from a friend**. Wait until its app has finished syncing before you switch the computer off. If the Share page does not show Google, this is the way to use.

**Give someone the same setup.** A code or a small file for someone who wants a server like yours, new and empty. It holds the features, the kinds and names of the worlds, their rules, and the settings you changed. It never holds the bot token, players, addresses or anything you built. Your friend chooses **Add a server**, **Something from a friend**. Other plugins are only named, because each has its own terms.

**Move this server.** One zip with the worlds, plugins, players and settings, for another computer or a hosting provider; the page shows the steps. The bot token and passwords for remote control are not in it.

## How much room a server takes

A new, empty server is about 260 MB: Paper and the Minecraft server it is built from take about 220 MB (they are needed to start), Cubora 35 MB and the world less than 10 MB. Geyser and Floodgate for phones, more worlds and backups come on top, and worlds grow as players explore. Java, about 190 MB, is there once for all servers, and so is a copy of Paper that makes the next server quicker to set up. What is uploaded for friends leaves out Paper, Java, backups and logs.

### Can my computer do it?

**Can my computer do it?** on the page for a new server (later on the **Launcher** page) looks at the processor, memory and disk, and says how many can play, while you play on it too or on another computer. **Another one** does the same for a computer that is not at hand, such as an old one in the cupboard. **Copy the text** gives you the facts and what the server needs, ready to paste into ChatGPT, Claude or another AI. Nothing is sent by the launcher.

## Sleep and the daily restart

Both are under **Server settings**, **Rest**, and off until you want them.

- **Sleep when nobody plays:** after 5 to 60 minutes without players the server stops and frees its memory. It stays in everyone's server list as asleep. Whoever joins wakes it up and waits at "Logging in" until it is on, usually less than a minute. Nobody is locked out, but the launcher has to stay open. The Discord bot sleeps too.
- **Phone and console players cannot wake a sleeping server by joining.** To them it looks off until a Java player joins, or you press **Wake it up** (also from a paired phone). The launcher warns about this when both are on.
- **/wake on Discord:** if your bot is connected in the launcher, it answers while the server sleeps. Anyone on your Discord server can type `/wake` to start it, also phone and console players.
- It can't sleep on a server with mods, or while friends run it in turns.
- **Restart every day:** at a time you choose. Players are told 5 minutes and 1 minute before.

## When it crashes

The **Home** page says in plain words what happened, such as too little memory, a port in use, a full disk, a damaged world or which plugin went wrong, with a button to the page where you can fix it. **Copy the report** is for asking on Discord or an AI: addresses, passwords and chat are left out.

## Worlds made by players

**Worlds**, **Add a world**, **Made by players** has worlds others sent in. One click brings one in. **Send in a world for everyone** makes a file from one of yours: [how it works](../community/README.md).

## Several servers

With one server, the launcher opens it at once. With several it asks which one. **All servers**, at the top of the menu, brings you back to the list. Servers can be on at the same time if each has its own port under Server settings. **Take off** on that page removes a server from the list and leaves its folder alone.

## Files, problems and history

**Files** shows the folder of the server. A settings file opens as a form (**Simple**) or as text; both change the same file, and comments stay. Changes count after a restart. The ten versions before the last save are under **Older versions**. What you delete goes to the bin of your computer. While the server is on, only text files can be renamed or deleted.

**Problems and lag**:

- **Find the lag** needs a running server with Cubora. Press it while it lags. It measures for ten seconds, or longer when the server is slow, and shows how much of a tick (50 ms) each plugin and each part of Minecraft takes. The numbers come from looking many times a second, so they are close, not exact.
- **What went wrong lately** counts the warnings and errors of the last five logs.
- **Search the logs** looks through up to 60 logs, also the packed ones of earlier days.
- **Report a problem** copies versions, plugins, frequent problems and the end of the console. Passwords, addresses and chat are left out, player names are not.

**History** reads the logs, so it goes back as far as they do. On a server with mods the logs do not say which commands players typed, only what operators changed. What is done in the launcher or on a phone is kept in `launcher-data/history.jsonl` beside the server.

## Looks and the Developer page

The **Launcher** page (also under **Themes** before a server is open) has six themes: dark, fully black, ocean, nether, end and light. The **Developer** page, under Server in the menu, has technical details of the server, its warnings and errors, its folders and links to the developer documents.

The memory slider suggests an amount for your number of players, from [measurements with test players](PERFORMANCE.md).

The home page shows whether the server is on, its Minecraft version, how many play, how fast it runs (20 ticks a second is full speed), its memory out of what it may use, the share of the processor, and the addresses. You can make someone who is playing an operator there. Time, weather and the game rules of a server with one plain world are on the **Worlds** page.

Every server on one computer has the same address; the port, the number after the colon, tells them apart. If you start a server while its port is taken, the launcher offers to stop the other server or to move this one to a free port.

## Updates

On Windows and Linux, **Update the launcher** (on the Launcher page, under Server settings, or from the list on the home page) downloads only the parts that changed, then closes the launcher and opens the new one. Stop your servers first. On Linux the `.deb` asks for your password and downloads the whole file. A Mac can't do this yet: download the new file. The Windows installer is not signed, so Smart App Control can block an update the same way as a first install.

## Desktop widget

On the **Home** page, switch on **Desktop widget**. A small window shows the server's name, whether it is on, who plays, the memory it uses, the IP (the one for friends, or the one on your Wi-Fi until there is one) and the Bedrock address. Drag it where you like; it stays there. On Windows it is on until you switch it off; elsewhere you switch it on yourself. It closes with the launcher.

On Windows it belongs to the desktop: it is above your wallpaper, also a moving one from [Wallpaper Engine](https://www.wallpaperengine.io) or [Lively](https://github.com/rocksdanister/lively), and it stays when you show the desktop (Win+D). Your other windows cover it, unless you switch on **Keep it above other windows**.

Version 1.0.0-beta.2 had widget wallpapers instead, which took the place of your own. The launcher removes them; choose your own wallpaper again if you used one.

## Phone control

Your phone as a remote for your servers. The server still runs on the computer, which has to be on, with the launcher open.

1. On the Home page press **Show the QR code** under **Control from your phone**. It is also in the menu under **Server**, **Phone control**. If Windows asks whether the launcher may use the network, allow it for private networks.
2. To use it outside your home too, switch on **From anywhere** and wait for **Ready**.
3. Scan the code (**Show the QR code** makes a new one) with the camera of the phone. Without From anywhere the phone has to be on the same Wi-Fi.
4. In the menu of the browser choose **Add to Home Screen** (on an iPhone it is under Share). It then opens like an app. For Android there is also a real app: [download `Cubora-Phone.apk`](https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Phone.apk), open the file and allow your browser to install apps when Android asks (the page you reach with the code has the same button, **Get the Android app**). Then scan the code and tap **I have the app: open in it**. The app needs From anywhere. It looks for a newer version once a day and shows **Update** at the top: it downloads it, Android asks, and you tap Update (the first time you also allow Cubora to install apps). Apps up to 1.0.0-beta.16 can't do that yet: download the new one once more in the browser and open it. Your computers stay. iPhones only allow apps from Apple's store, so there it is the home screen.

What is on the phone:

- **Home:** how the server is, start, stop, backup, and actions of your own. **Edit** adds one or changes one: time or weather, a text in the chat or on every screen, items, effects, sounds, the server itself, waiting, or any command, up to ten in a row. All phones share the actions of a server.
- **Players:** tap a name to teleport, heal, feed, change the game mode, kick or ban. Pranks are there when their feature is on.
- **World:** time, weather, difficulty and rules, for each world.
- **Performance:** speed (20 ticks a second is full speed), processor, memory and players over the last two hours, and which world costs the most. Hold a finger on a line to read a moment. The launcher measures only while a phone is paired.
- **More:** the pages of the launcher in a form that fits the phone.
- **Only on the computer:** setting up a server, connecting or removing the bot, building the Discord server, sharing, an address from playit.gg, inviting people, and everything that needs a file from the computer.
- Messages about who joins, or that the server went off, come while the page is open. A closed page can't notify you.

### Inviting a friend

With From anywhere on, **Make an invitation link** gives you a link for one person and one server. It works once, for a day, and you can take it back. Two kinds:

- **Help:** start, stop, backup, your actions, players (teleport, heal, game mode, kick), worlds and performance. No typed commands, operators, bans, plugins, settings or console, and they see no addresses of your home.
- **Everything with this server:** all you can do on your own phone, but only for this server. That includes commands and plugins, and a plugin can do anything on your computer. Only for someone you trust fully.

It works the other way round too: when the server runs at a friend, they invite you, and both computers are in your app under **My computers**. Remove a phone on the same page at any time.

### How it stays safe

- Only a phone with a code or an invitation gets in, and each works once. Every message between the phone and the launcher is encrypted with a key only those two have, and works only once. What an invited person may do is checked on the computer.
- **From anywhere** downloads [cloudflared](https://github.com/cloudflare/cloudflared), Cloudflare's open source program, and opens a [quick tunnel](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/). Your router stays closed and your address is not shown to the phone. The tunnel's address is new at every start, so the launcher leaves it, encrypted, on [ntfy.sh](https://ntfy.sh), where your phones find it. Both services see that something is sent and from which addresses, but not what. Both are free and promise nothing: now and then it can be away for a while. At home it still works without them if you pair the phone while From anywhere is off.
- The page itself is a small one on GitHub Pages, or in the Android app. It keeps the keys, and runs what each launcher shows in a closed box, so that the computer of a friend can't reach the keys of yours.
- On an iPhone the key is part of the address on the home screen, so don't send that address to anyone.
- At home, without From anywhere, the page comes without https, because browsers accept no certificate for an address at home. Use that only in a network you trust, not in a café or school. Do not open its port in your router.

If the phone says that the launcher does not answer: is the computer on and awake, and the launcher open? Without From anywhere: is the phone on the same Wi-Fi, not on mobile data or a guest network? Your router may have given the computer a new address; then pair the phone again.

## Good to know

- The server and the bot are on while the launcher is open. Closing it saves and stops the server. The computer does not fall asleep while the server runs.
- **Discord bot** builds the Discord server (one button deletes the old channels and makes everything new, after asking; **Build the server** lets you choose the parts and keep channels), writes as the bot, and changes its name, pictures and what it is playing.
- **Features > Your Discord** has the channels, roles, welcome, log, AutoMod and more of each Discord server of the bot. The server has to be on, and the bot connected.
- Changes on the Features page work at once while the server runs. While it is off they wait for the next start.
- The bot token is stored encrypted by Windows, macOS or the key ring of your Linux desktop. Without a key ring it is in a file only your user can read. It never goes into the server folder or a backup.
- The key for your playit.gg account is in the launcher's own folder, in a file only your user can read. The playit program runs only while a server with an address is on, or while an address is being made.
- On the **Sounds** page you record sounds of the game yourself, see [SOUNDS.md](SOUNDS.md).
- A backup holds worlds, plugins and settings. Restoring keeps what was there in a folder beside the server. Backups are on the same disk, so copy important ones elsewhere.
- The launcher sends no statistics. It contacts papermc.io (Paper), on a server with mods fabricmc.net, neoforged.net or minecraftforge.net, adoptium.net (Java; azul.com when it is down), discord.com (your bot), playit.gg (only after you asked for an address), Cloudflare and ntfy.sh (only while From anywhere is on; Cloudflare also while the challenge Be the sounds is played), github.com (updates and playit's program), Google (only after you sign in there) and Mojang (the faces on the Players page, asked by account id, and the game's own sounds when you record one), when it needs something there. Paper itself also contacts Mojang.

## When something does not work

| Problem | What to do |
|---|---|
| The server does not start | The Console page says why in its last lines |
| "Something else already uses port 25565" | Another Minecraft server is running. Close it, or change the port under Server settings |
| "... is already on, and both use port 25565" | Stop the other server, or give one of them another port under Server settings |
| Friends at home can't join | Allow Java in the firewall, and check that everyone has the same Minecraft version |
| Friends elsewhere can't join | They need the address from the Home page, and it has to say **Friends can join now** |
| "The playit program closed by itself" | A virus scanner may block it. Allow `playitd`, then press **Try again** |
| "You are not whitelisted" | Add the name on the Players page |
| The bot stays offline | Discord bot page, **Check again** |
| The microphone does not work | Windows: Settings > Privacy & security > Microphone, allow desktop apps. Or record with something else and press **Use a file** |
| The AppImage does not open | Use the `.deb`, or start it with `--appimage-extract-and-run` |

More in [TROUBLESHOOTING.md](TROUBLESHOOTING.md).

## Google sign-in

With it, an email address is all it takes to let a friend run a server too. The launcher only asks for the permission `drive.file`, so it can not see anything else in a Drive. That is also why a friend picks the server once on Google's page.

## Work on it

Needs Node.js 22 or newer.

```bash
cd launcher
npm ci
npm run plugin -- /path/to/cubora.jar   # or build the plugin first and leave out the path
npm start
npm test
npm run dist                               # installers for the system you are on, in dist/
```

Windows installers are built on Windows and macOS ones on a Mac; the workflow **Launcher installers** does all three. The code is described in [CODE_MAP.md](CODE_MAP.md).
