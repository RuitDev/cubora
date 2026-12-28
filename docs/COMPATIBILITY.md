# Compatibility

## Server

| Minecraft (Paper) | Java | State |
|---|---|---|
| 1.20.1 | 17 | Supported, oldest version |
| 1.20.2 to 1.21.10 | 17 or 21 | Should work |
| 1.21.11 | 21 | Supported |
| 26.1.1 to 26.2 | 25 | Should work |
| 26.3 | 25 | Supported |
| 26.4.1 | 25 | Early Paper builds, keep good backups |
| Older than 1.20.1 | | Not supported |

- **Paper only.** Forks such as Purpur and Pufferfish are close to it but not supported. Spigot and CraftBukkit lack parts Cubora needs. Folia is not supported.
- One jar for all versions. It is Java 17 bytecode, built against the API of 1.20.1.
- Behind Velocity or BungeeCord, install Cubora on the Paper servers, not the proxy. Each server has its own data.

## Discord

Built with JDA 6.7.0. The bot runs inside the server and is offline when the server is. It uses 99 of the 100 slash commands Discord allows for a bot.

## Storage

SQLite, in `plugins/Cubora/cubora.db`. MySQL and other databases are not supported. One server per database file.

## Other plugins

| Plugin | Versions |
|---|---|
| Vault, PlaceholderAPI, LuckPerms | 1.7.3, 2.12.3, 5.5.95 |
| WorldEdit and WorldGuard | 7.3.1 and 7.0.9 on 1.20.1 (these need Java 21); 7.4.7-beta-01 and 7.0.22 on 26.3 |
| FastAsyncWorldEdit and WorldGuard | 2.16.3 and 7.0.17 on 1.21.11 |
| EssentialsX | 2.20.1 and 2.22.1: takes over money, homes and warps |
| Geyser and Floodgate | Geyser 2.12.2 on 26.3 |

Cubora has some of the same commands as EssentialsX and CMI. Running both works, but decide whose `/home` you want: switch off the module here, or the command there.

A version that is not listed can still work. Try it on a copy of your server and run `/cubora check`.
