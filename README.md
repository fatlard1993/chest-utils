# Chest Utils

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/chest-utils"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Every chest gets a row of buttons: sort, dump, top up, empty. Another locks it to you, a sneaking click with a dye paints it, and sorting refills your hotbar, keeping your own layout if you lock the hotbar.

![A chest open on this mod's screen, its row of buttons along the top](screenshots/chest-buttons.jpg)

**Every chest gets a row of buttons** beside its name: sort what is in it, dump your pack into it, top up only the stacks it already has, empty it into your pack, or top off your own part-used stacks from it. Barrels, chest minecarts and chest boats get the same row. Your own inventory screen gets a sort button too, because tidying your pack is wanted standing in a field and not only while looking into somebody's chest.

**Chests and barrels can be painted.** Sixteen colours, applied with a dye you already have to a chest or barrel already placed. No recipe, no new item, no emptying and replacing the chest to recolour it.

**Shulker boxes take armor trims.** Any of the eighteen smithing templates, in any trim material, on a box of any color, with everything in it left where it was.

## The buttons

Solid arrows move everything. Outline arrows move only what the far side already has: the one you want when you are restocking a chest rather than dumping into it.

| On a chest | |
|---|---|
| Sort | Tidy the chest's contents |
| Dump (solid up) | Everything from your pack into the chest |
| Top up (outline up) | Only into stacks the chest already has |
| Empty (solid down) | Everything from the chest into your pack |
| Top off (outline down) | Only into stacks your pack already has |
| Search (magnifier) | Swap the row for a search field |
| Pattern (off the right edge) | Automatic, Christmas or normal |

## What else it does

- **The lock.** The button beside a chest's name locks it: a locked chest can only be opened, broken or painted by whoever locked it, or an op. Press it again and the lock goes public; a third press unlocks it. `/chest-lock share <player>` lets somebody in.
- **Sorting** takes its order from the creative menu, and refills your hotbar rather than filing it away.
- **The hotbar lock**, a star just off the right edge of your own inventory screen, says whether sorting lays your hotbar out by one rule or keeps the arrangement you have and only fills it.
- **Painting.** Sneak and right-click a placed chest or barrel with any of the sixteen dyes; break it and the dye comes back to you. At Christmas, painted chests are wrapped in their own colour.
- **Trimming.** A shulker box goes in a smithing table with an armor trim template and a material, as armor does, and wears the pattern in your hand, in a chest and where you put it down.

## Learn more

- [The buttons, search, drag and scroll](docs/buttons.md): searching a chest, the take-only pair on a loot chest, the narrator, dragging and scrolling stacks, and [Loot Ender](https://github.com/fatlard1993/loot-ender)'s chests.
- [The lock](docs/lock.md): private and public locks, hoppers, jukeboxes, other mods' workers, places with no lock, and sharing one with `/chest-lock`.
- [Sorting and the hotbar lock](docs/sorting.md): the order a sort follows, and what the hotbar lock does locked and unlocked.
- [Painting a chest or a barrel](docs/painting.md): dyes, repainting, Christmas wrapping and the pattern button, and why colour belongs to the placed chest.
- [Trimming a shulker box](docs/trimming.md): what it takes, what it keeps, and what a player without Pandorical sees.
- [With other mods](docs/other-mods.md): what Loot Ender, Shulker Browser, Dead Heads, Big Boats, Copper Golem Workers, PvP Dimensions, Learning Blocks, Let's Cook and Block Tip do with chests here.

## For server owners

### Pandorical

Chest Utils runs server-side, with [Fabric API](https://modrinth.com/mod/fabric-api) and [Pandorical](https://github.com/fatlard1993/pandorical) beside it: the server will not load this mod without them. Every screen, button, glyph and chest colour here is declared through Pandorical and drawn by it.

No Chest Utils jar is needed on a client. A player needs Pandorical and nothing else.

### Loot Ender's lockpicks

Loot Ender's lockpicks leave the locks here alone unless its server config says otherwise: `pick_player_locks` is `never` by default.

### Mods that do the same job

Inventory Profiles Next and Inventory Sorter sort containers too. Each is listed as a conflict in this mod's manifest, so the loader says so at startup.

### Development

Installing, building and the map of the source are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
