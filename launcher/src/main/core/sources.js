'use strict';

/** Every outside address the launcher talks to. Nothing else is contacted, and nothing about the user is sent.
 * A resource pack is fetched from the address the user types. */
module.exports = {
  paper: 'https://fill.papermc.io/v3/projects/paper',
  java: 'https://api.adoptium.net/v3',
  javaSpare: 'https://api.azul.com/metadata/v1/zulu/packages',
  discord: 'https://discord.com/api/v10',
  discordPictures: 'https://cdn.discordapp.com',
  mojangName: 'https://api.mojang.com/users/profiles/minecraft',
  mojangProfile: 'https://sessionserver.mojang.com/session/minecraft/profile',
  mojangVersions: 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json',
  mojangFiles: 'https://resources.download.minecraft.net',
  playitApi: 'https://api.playit.gg',
  playitProgram: 'https://github.com/playit-cloud/playit-agent/releases/download',
  cloudflared: 'https://github.com/cloudflare/cloudflared/releases/download',
  ntfy: 'https://ntfy.sh',
  phoneApp: 'https://ruitdev.github.io/cubora/phone/',
  recordPage: 'https://ruitdev.github.io/cubora/phone/record.html',
  communityWorlds: 'https://ruitdev.github.io/cubora/worlds/',
  googleSignIn: 'https://accounts.google.com/o/oauth2/v2/auth',
  googleToken: 'https://oauth2.googleapis.com/token',
  googleRevoke: 'https://oauth2.googleapis.com/revoke',
  drive: 'https://www.googleapis.com/drive/v3',
  driveUpload: 'https://www.googleapis.com/upload/drive/v3',
  modrinth: 'https://api.modrinth.com/v2',
  geyser: 'https://download.geysermc.org/v2/projects',
  releases: 'https://api.github.com/repos/RuitDev/cubora/releases/latest',
};
