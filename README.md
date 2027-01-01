<div align="center">

<img src="docs/images/banner.jpg" width="100%" alt="Cubora: bring back peak Minecraft. Free and open source, all of it.">

# Cubora by Ruit

**Launch your Minecraft server within minutes**

**Everything is open source. Let's revive peak Minecraft.**

Your own Minecraft server on your own computer: one address for your friends, and your phone as the remote. Friends on phones and Windows (Bedrock edition) can join, and so can players without a Microsoft account. Play plain survival, or a world where everyone is ten times smaller.

### A phone can't run the server

The server runs on a **computer** (Windows or Linux), or at a hosting provider with [the plugin](#download). The Android app and the phone page **only control it**. The invitation link and the code to scan come from the **Cubora Launcher on that computer**, under **Phone control**, so install the launcher there first.

**Near-zero ping for you:** the server runs on the computer you play on. Your friends get the ping their connection to you allows.

<a href="https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Launcher-Windows.exe"><img src="docs/images/download-windows.svg" width="420" alt="Download Cubora for Windows"></a>

<a href="https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Phone.apk"><img src="docs/images/download-android.svg" width="420" alt="Download the Cubora server manager for Android"></a>

**Windows:** one click downloads the `.exe`. Windows warns about it: press **More info**, then **Run anyway**.

⚠️ **No "Run anyway" button?** Then it is **Smart App Control** in Windows 11, which blocks Cubora because the file has no paid signature yet.<br>
For now it has to be **off** to run Cubora. That lowers the protection of your whole PC, so [read this first](docs/LAUNCHER.md#if-smart-app-control-blocks-it).<br>
There is no signed version yet.

**Android:** open the downloaded file and allow your browser to install apps when Android asks. The app does not run a server: it controls one that the Cubora Launcher runs on a computer.

**You need:** Windows 10 or newer (64-bit), macOS or Linux, 8 GB of memory and about 2 GB of free disk. Friends need Minecraft (Java or Bedrock). The Android app needs Android 8 or newer.

[Mac, Linux and other downloads](#download)

[![Release](https://img.shields.io/github/v/release/RuitDev/cubora?include_prereleases&label=release&color=6cc24a)](https://github.com/RuitDev/cubora/releases/latest)
[![Paper 1.20.1+](https://img.shields.io/badge/Paper-1.20.1%20and%20newer-6cc24a)](docs/COMPATIBILITY.md)
[![Licence: AGPL-3.0](https://img.shields.io/badge/licence-AGPL--3.0-6cc24a)](NOTICE.md)

[Features](#what-is-in-it) · [Guide](docs/LAUNCHER.md) · [Translate](#help-translate-it-takes-one-file) · [Report a problem](https://github.com/RuitDev/cubora/issues) · [Help build it](#help-build-it)

**Like it? [⭐ Star Cubora on GitHub](https://github.com/RuitDev/cubora).** It is free for hosts and players, and a star helps others find it.

<sub>Social</sub><br>
<a href="https://discord.gg/YEbB3juR5r"><img src="docs/images/discord.svg" width="190" alt="Cubora on Discord"></a>
<a href="https://www.youtube.com/@getcubora"><img src="docs/images/youtube.svg" width="190" alt="Cubora on YouTube"></a>
<a href="https://www.tiktok.com/@getcubora"><img src="docs/images/tiktok.svg" width="190" alt="Cubora on TikTok"></a>
<a href="https://www.instagram.com/getcubora/"><img src="docs/images/instagram.svg" width="190" alt="Cubora on Instagram"></a>

</div>

![The hub village that Cubora builds: houses with market stalls around a big oak](docs/images/hub-village.jpg)

One download sets up everything and starts the server. It begins as normal Minecraft, and then you switch on what you like.

## Your phone is the remote

![Phone control: the server's status and actions, the players, the world's time, weather and rules, and performance graphs](docs/images/phone.png)

Your server stays on your computer. The phone only controls it, like a remote.

1. **On the computer,** open **Phone control** in the launcher and switch it on. To use it away from home, switch on **From anywhere** too.
2. **Press Pair a phone** and scan the code with the camera of your phone.
3. **Tap Connect.** It works in the browser (add it to the home screen), and on Android also [as an app](https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Phone.apk), which needs From anywhere.

What you can do from there:

- **Start, stop, restart and back up** with one tap, and see who is on.
- **Players, worlds, weather, rules** and nearly every setting of the launcher.
- **Performance** over the last two hours: speed, processor, memory, players.
- **Your own actions:** one button that does up to ten things in a row.
- **Invite a friend** who can fix the server when you can't, with only the rights you give.
- **iPhone and Android.** Everything is encrypted between the phone and your computer ([how it works](docs/LAUNCHER.md#phone-control)).

The computer has to be on, with the launcher open.

## Only playing? It is for you too

- **See who is on** your friends' servers before you start Minecraft, in the launcher and on your phone, and get a message on the computer when somebody comes on.
- **Join faster:** one press puts a server into Minecraft's list. A link shows your friends who is on and how to join.
- **Keep your singleplayer worlds safe** with copies, and turn one into a server for friends when you like.

## Already have a server?

**Move my server here** in the launcher takes it from [Aternos](https://aternos.org), another hosting provider or your own computer, and says step by step what to do.

## Why Cubora

- **No command line, no config files.** The launcher gets Java, Paper and the plugin, and runs the server.
- **One address for your friends,** without touching your router.
- **Bedrock players** on phones and Windows can join too.
- **Players without a Microsoft account** can join if you switch online mode off. Then anyone can use any name, so Cubora offers password login ([what to know](docs/LAUNCHER.md#online-mode-and-password-login)).
- **Challenges and Manhunt,** like in the viral shorts: tiny players, random drops, rising lava, one health bar for everyone.
- **Several game modes on one server:** Survival, Lifesteal, Skyblock, One Block, creative plots, duels, Crystal Chaos and parkour, each in its own world, with a lobby.
- **A Discord bot that lives inside the server.** One shared chat, and it builds your Discord server for you.
- **Take turns.** Friends can run the same world on their own computers, one after another.
- **More than 100 features, each with a switch.** Turning one off keeps its data.
- **Free and open source.** No premium version, no statistics.

## Download

**On your own computer:** the launcher sets up everything.

| Windows | Mac | Linux |
|---|---|---|
| [**Download for Windows**](https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Launcher-Windows.exe) | [**Apple chip (M1 or newer)**](https://github.com/RuitDev/cubora/releases/download/v1.0.0-beta.20/Cubora-Launcher-macOS-arm64.dmg) · [**Intel**](https://github.com/RuitDev/cubora/releases/download/v1.0.0-beta.20/Cubora-Launcher-macOS-x64.dmg) | [**Ubuntu, Debian, Mint**](https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Launcher-Linux.deb) · [**Other**](https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Launcher-Linux.AppImage) |

**At a hosting provider, or on a Paper server you already have:** you only need the plugin, [**download it here**](https://github.com/RuitDev/cubora/releases/latest/download/cubora.jar).

**On your phone** (only a remote, it cannot run the server): scanning the code in the launcher needs no download. Android users can also [**download the app**](https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Phone.apk).

> **This is a beta.** Try it on a new server first, keep backups, and [tell us](https://github.com/RuitDev/cubora/issues) what breaks.

## Start in five minutes

### With the launcher

1. Install it and choose **Make a new server**, or bring in one you already have. Windows and macOS warn about it, because it is not signed with a paid certificate. [What to do then](docs/LAUNCHER.md#install-it).
2. Choose **Vanilla** (normal Minecraft with small extras you can switch off), **Cubora** (all game modes and features, in one world or several with a lobby) or **Mods** (a modpack in one click or your own mods, without most of Cubora's features; friends get the same mods from their launcher).
3. Connect a Discord bot, or skip it.
4. Press **Install**, then **Start**. Join with the address `localhost`.

The page **How friends join** in the launcher shows how others reach your server. The server and the bot are on while the launcher is open.

| Your server at a glance | Every feature has a switch |
|---|---|
| ![The launcher's home page: the server is on, with buttons to restart and stop it](docs/images/launcher-home.png) | ![The launcher's features page: a list of features, each with a switch](docs/images/launcher-features.png) |

### With the plugin

1. Put the plugin file into the `plugins` folder of your Paper server and restart it.
2. In the game, type `/setup`, or pick a ready-made server type with `/profiles`.
3. Type `/cubora check`. It says what still needs fixing.

[`INSTALL.md`](INSTALL.md) has the details and shows how to create the Discord bot. Never share its token.

## What is in it

Everything below is in the download, free, and has its own switch. [The full list](docs/FEATURE_CATALOG.md) says what each feature does and which command it has.

### Challenges, like in the viral shorts

| | |
|---|---|
| **Your size** | 10 times smaller, tiny with tiny legs, 10 times bigger |
| **Your blocks** | Every block drops a random item, or a whole stack |
| **The ground** | The floor is lava, the lava rises, or only one kind of block is safe to stand on |
| **Your friends** | One health bar for everyone, or Death swap, where all change places every five minutes |
| **Surprises** | A random potion effect every minute, only one letter allowed, say it and it's gone, grow as you mine |
| **Manhunt** | One runs to beat the dragon, the others hunt with a compass |

Mix several in one world, or let chance draw a new one every 20 minutes ([guide](docs/TWISTS.md)).

### Fun with friends

- **Pranks:** fake lag, a fake ban, chicken rain, explosions that aren't, scary sounds, songs only they hear, a spinning view, things that vanish and come back
- **Your own sounds:** record your oink, ouch or munching, and the game plays it ([guide](docs/SOUNDS.md))
- **Hide among the sheep:** look like one of the flock while a seeker looks for you
- **Duels:** one lobby for 1v1 with kits, Bridge, Fireball, free-for-all, sumo, spleef, TNT run, parkour, hide-and-seek, team fights, team deathmatch, capture the flag
- **Events:** tournaments, treasure hunts and world bosses

### Game modes and worlds

- **Several worlds on one server,** each with its own rules, features and items ([guide](docs/WORLDS.md))
- **Game modes:** Survival, Lifesteal, Hardcore, Crystal SMP, Manhunt, Challenges, Skyblock, One Block, Creative, Creative Plots, Duels, Crystal Chaos, Parkour, Endless Parkour, Prison mines, Team Land Claims, Roleplay, or one of your own
- **A lobby:** a ready-built village with figures that take you to each game mode, and an endless parkour. Or bring your own build
- **Ready-made server types** that switch on what fits together, or your own mix

### Discord and Minecraft, connected

- **One shared chat** between the game and a Discord channel
- **Linked accounts, shared ranks and shared bans:** what you are on one side, you are on the other
- **Your Discord server built for you,** with a preview, in six themes
- **Tickets, giveaways, role menus, levels, suggestions, applications, own voice rooms, welcome pictures, moderation and logs**
- **Run the server from Discord:** who is on, settings, kicks, warnings about lag and backups

### Everyday play

- **Getting around:** homes, warps, teleport to friends, random teleport, spawn
- **Together:** friends, parties, teams, private messages, mail
- **Ranks** such as VIP or Helper, with colours in chat and rights of their own
- **Money:** shops, chest shops, auctions, trading, jobs, a bank, bounties
- **Goals:** daily quests and rewards, achievements, seasons, crates, statistics
- **Items:** starter kits, a double ender chest and workstation commands

### The launcher

- **A server in a few clicks:** it gets Java, Paper and the plugin, or takes over a server you have
- **One address for your friends** through playit.gg, without touching your router
- **Everything with buttons:** players, worlds, features, time, weather, memory, updates, backups
- **Phone control** from anywhere, with invitations for friends
- **Several servers,** and friends who take turns running the same one
- **Can your PC do it?** An honest estimate, also for the old one in the cupboard, and a text to ask any AI
- **Sleep when nobody plays,** if you like: friends still see the server, and whoever joins wakes it up
- **A crash in plain words,** with a button to what helps
- **Help a friend run theirs:** type their address, ask for access, and they decide what you may do
- **Worlds made by players,** ready to add, and yours can be next ([send it in](community/README.md))
- **A desktop widget** that shows who is on, and themes to choose from
- **Updates itself,** and downloads only what changed
- **Ready to translate** into any language ([it takes one file](docs/TRANSLATING.md))

### Safe and in your hands

- **Protection:** Land Claims, block history with undo, spawn protection, chat filter, whitelist, password login for servers with online mode off
- **For your helpers:** reports, warnings, mutes, appeals, maintenance mode, an activity log
- **Backups, health and security checks**
- **Your own commands, menus and automations** without programming, and [addons](docs/ADDONS.md) with it

![The hub village from above, in a valley with forest, fields and a river](docs/images/hub-from-above.jpg)

- **Works with** Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser. None is required. See [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md).
- **Coming from EssentialsX?** `/datamove` takes over homes, warps and money.
- **Your data stays with you,** in a file on your server. [`SECURITY.md`](SECURITY.md) lists everything that leaves it.

## Help translate, it takes one file

**Send one file to Claude, get Cubora in your language, and your name on GitHub.** No programming, and no experience with GitHub needed.

1. Download [the one file with every English text](translations/en/all.yml) (the **Download raw file** arrow).
2. Attach it to Claude or another AI with [the prompt from the guide](docs/TRANSLATING.md), then check the result.
3. Make a free [GitHub account](https://github.com/signup), open [the upload page](https://github.com/RuitDev/cubora/upload/main/translations), drag in a folder named after your language code (such as `hu` or `de`) with the file in it, and press **Propose changes**, then **Create pull request**.

When it is accepted, your GitHub name is listed among the project's contributors and in [the list of translators](translations/README.md). [The full guide](docs/TRANSLATING.md).

## Send in a world

Your parkour, town or adventure can be in the launcher for everyone, with your name beside it. The launcher makes the file; you send it by [pull request](https://github.com/RuitDev/cubora/upload/main/community/worlds) or in a ticket on [Discord](https://discord.gg/YEbB3juR5r). [How it works](community/README.md).

## Help build it

You don't have to know Java. Translating, testing a Minecraft version and improving a guide all help.

- [Your first contribution](docs/FIRST_CONTRIBUTION.md), step by step
- [Make your own addon](docs/ADDONS.md), a small plugin that builds on Cubora
- [First tasks](docs/FIRST_TASKS.md) that are ready to pick
- [Share an idea](docs/IDEAS.md)
- [Rules for code](CONTRIBUTING.md)

To build the plugin yourself you need JDK 17 or newer and Maven:

```bash
git clone https://github.com/RuitDev/cubora.git
cd cubora/plugin
mvn -B -q verify     # makes target/cubora.jar
```

The plugin's code is in [`plugin/`](plugin/), the launcher's in [`launcher/`](launcher/).

## More

[Help](SUPPORT.md) · [Troubleshooting](docs/TROUBLESHOOTING.md) · [All documents](docs/README.md) · [Changelog](CHANGELOG.md) · [Security](SECURITY.md) · [AGPL licence and credit](NOTICE.md)

If you like Cubora, a star helps others find it.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
