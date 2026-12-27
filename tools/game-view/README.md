# Pictures of the real game

Menus have to be judged as players see them. This starts a Paper server with the plugin from this branch, joins it with the real Minecraft on a screen that exists only in memory, types, clicks, and takes pictures.

## Taking them

On GitHub: **Actions**, **Game pictures**, **Run workflow**. Choose a Minecraft version (1.21.6 or newer has button screens) and a file from `steps/`. After five to ten minutes the pictures are under **Artifacts** of the run.

With the command line:

```
gh workflow run game-view.yml --ref <branch> -f version=1.21.11 -f steps=menus
```

The run also names a git blob in its notes with the same pictures, for those who can't download artifacts; `publish.sh` says how to get it.

## Steps

One step per line in `steps/<name>.txt`:

| Step | What it does |
|---|---|
| `console <command>` | Types into the server's console |
| `until <seconds> <text>` | Waits until the console says this after the last `console`; the run fails if it doesn't |
| `wait <seconds>` | Waits |
| `join` | Starts Minecraft and joins as `Viewer` |
| `chat <text>` | Opens the chat, types and presses Enter. Does nothing useful while a menu is open |
| `key <name>` | Presses a key, such as `Escape`. With no menu open, Escape opens Minecraft's own menu |
| `type <text>` | Types into the field that was clicked |
| `click [x y]`, `right [x y]`, `move x y` | The mouse; the screen is 1280 by 720 |
| `shot <name>` | Takes a picture |

In a button screen with a **Back** button, Escape goes back, so a chest behind it needs a second Escape.

Minecraft is downloaded from Mojang for each run and never kept or shared. The server is in offline mode, takes nobody else in, and is gone when the run ends.
