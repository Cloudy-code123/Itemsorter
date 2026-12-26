# Item Sorter (Fabric, Minecraft 26.4.1)

Type `/sort` and your own character sorts your storage like a player would:

1. [Baritone](https://github.com/cabaletta/baritone) walks you to every chest near you, one by one, and you look inside.
2. It works out where every item belongs, by category.
3. You walk between the chests, take items out, carry them in your empty inventory slots and put them where they belong.

## Install (on your own computer)

You need [Fabric Loader](https://fabricmc.net/use/) 0.20.1+ for Minecraft 26.4.1. Put these three files in
`.minecraft\mods`:

- `build\libs\itemsorter-2.0.0.jar`
- `libs\baritone-api-fabric-1.20.0-4-g85d16b11.jar`
- [Fabric API](https://modrinth.com/mod/fabric-api) for 26.4.1

Remove `itemsorter-1.0.0.jar` if you installed it. It works in singleplayer and on servers, and the server doesn't
need the mod.

> **Servers:** many servers ban Baritone and other automation. Only use this where it is allowed.

### About this Baritone build

Official Baritone has no release for Minecraft 26.4 yet. This jar is the official source plus the 26.4 update from
[pull request #5199](https://github.com/cabaletta/baritone/pull/5199) (commit `85d16b11`, by a contributor, not yet
merged), built here. Replace it with the official release when there is one.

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

Needs JDK 25 or newer.

```
.\gradlew.bat build               # jar in build\libs
.\gradlew.bat runClientGameTest   # plays /sort in a real world and checks the result
```

