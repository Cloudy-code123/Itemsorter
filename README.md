# Item Sorter (Fabric, Minecraft 26.4.1 and 26.2)

Type `/sort` and your own character sorts your storage like a player would:

1. [Baritone](https://github.com/cabaletta/baritone) walks you to every chest near you, one by one, and you look inside.
2. It works out where every item belongs, by category.
3. You walk between the chests, take items out, carry them in your empty inventory slots and put them where they belong.

## Install (on your own computer)

You need [Fabric Loader](https://fabricmc.net/use/) 0.20.1+. Put three files in `.minecraft\mods`. Pick the
column for your Minecraft version. Don't mix them.

| File | Minecraft 26.4.1 | Minecraft 26.2 |
|---|---|---|
| Item Sorter | `build\libs\itemsorter-2.0.0+26.4.1.jar` | `build\libs\itemsorter-2.0.0+26.2.jar` |
| Baritone | `libs\baritone-api-fabric-1.20.0-4-g85d16b11.jar` | [`baritone-api-fabric-1.19.0.jar`](https://github.com/cabaletta/baritone/releases/tag/v1.19.0) (download it) |
| [Fabric API](https://modrinth.com/mod/fabric-api) | the one for 26.4.1 | the one for 26.2 |

See [Build](#build) to make the Item Sorter jar. Remove older Item Sorter jars if you installed them. It works in
singleplayer and on servers, and the server doesn't need the mod.

> **Servers:** many servers ban Baritone and other automation. Only use this where it is allowed.

### About the Baritone jars

For 26.4.1, the jar in `libs` is not an official release. It is a build of Baritone's 26.4 update.
For 26.2, it is the official Baritone 1.19.0 release.

Baritone is copyright its authors (leijurv, Brady and contributors) and licensed under LGPL-3.0 with an anime
exception. See [the copyright notice](libs/BARITONE-NOTICE.md).

## Commands

| Command | What it does |
|---|---|
| `/sort` | Sorts every chest within 5 chunks of you |
| `/sort 2` | Same, with a range of 1 to 8 chunks |
| `/sort stop` | Stops. Anything you are carrying stays in your inventory |

Sorting also stops if you close the chest screen, take damage or leave the world.

## Tips

- **Empty your inventory first.** Only empty slots are used to carry items, so more empty slots means fewer trips.
  Your own items are never touched. At least one slot must be empty.
- It takes a while, like doing it by hand: a test with 10 chests and about 2,700 items took 3 minutes.
- Let it drive. Don't move or click while it sorts.
- Only chunks your game has loaded are searched.

## How it sorts

- Items are grouped like the Creative inventory: building blocks, colored blocks, natural blocks, functional blocks,
  redstone, tools, combat, food, ingredients, spawn eggs.
- Partial stacks of the same item are combined. Names, enchantments and damage are kept.
- Each category gets its own chest when there is room. With too few chests, categories share.
- Chests near each other are filled top row first.

## What it touches

- Sorted: chests, double chests, trapped chests and copper chests. Opening a trapped chest powers its redstone.
- **Every** chest in range is included, also ones feeding farms or redstone machines, and unopened loot chests
  (opening them creates their loot). Check the range first.
- Not touched: barrels, shulker boxes, ender chests, hoppers.
- Skipped, with a chat message: chests with a block on top, locked chests, and chests you can't walk to. Baritone
  is not allowed to break or place blocks, so it can't open a way in.
- There is no undo.

## Build

Needs JDK 25 or newer. The build makes a jar for 26.4.1 unless you pick 26.2. Keep the quotes, PowerShell needs
them.

```
.\gradlew.bat build               # 26.4.1 jar in build\libs
.\gradlew.bat runClientGameTest   # plays /sort in a real world and checks the result

.\gradlew.bat build "-Pminecraft_version=26.2"               # 26.2 jar
.\gradlew.bat runClientGameTest "-Pminecraft_version=26.2"
```

