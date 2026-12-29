# The lock

The button beside a chest's name locks it: a locked chest can only be opened, broken or painted by whoever locked it, or an op. Barrels lock the same way; chest minecarts, chest boats and loot copies have no lock button. No key item, no configuration: locking is a claim, sized for a server where the threat model is housemates. A double chest locks as a whole (including a chest placed against a locked single later), and anyone refused is told whose lock it is.

Press it again and the lock goes public: anyone can open the chest, but only the owner or an op can break it, paint it, or change the lock. That is the community chest at spawn, which everyone should be able to use and nobody should be able to walk off with. A third press unlocks it. The switch itself only ever answers to the owner or an op, whichever state it is in.

The mods menu lists every chest you have locked, in every dimension, with an unlock beside each, so the one locked in a base three dimensions ago does not need walking back to.

[Let's Cook](https://github.com/fatlard1993/lets-cook)'s ice boxes lock the same way, every box joined into one cabinet together, and one set down against a locked cabinet later comes under its lock.

An explosion leaves a locked chest standing, whichever state its lock is in.

Hoppers still work a locked chest: automation is the owner's own plumbing. Nobody the lock keeps out can lay any, though: they cannot set a hopper above or below the chest, or join a chest of their own onto it. A hopper minecart takes nothing from a locked chest unless its lid is public, and an ordinary copper golem still sorts out of a locked copper chest.

A jukebox under a locked chest plays its discs as a playlist for anyone to hear, but only someone the chest would open for can eject a disc from it or put one in: otherwise every click would drop one of the chest's discs on its lid and pull out the next.

A worker from another mod (a copper golem from [Copper Golem Workers](https://github.com/fatlard1993/copper-golem-workers), an NPC) is held to its owner's access, whether or not the owner is online: it opens and breaks what its owner could. A worker nobody owns opens only a public chest and breaks no locked one.

Some places have no lock switch at all: another mod can say a chest there is not to be locked, as [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) does inside its arenas, where taking from the other team's chest is half the game. A lock put on before stays until its owner takes it off.

### Sharing one

Look at the chest and use `/chest-lock`:

| | |
|---|---|
| `/chest-lock share <player>` | Let them in |
| `/chest-lock unshare <player>` | Shut them out again |
| `/chest-lock list` | Who can use this chest |

The chest is the one under your crosshair, the same way the lock went on.

Look at a locked chest with [Block Tip](https://github.com/fatlard1993/block-tip) installed and it tells you whose it is before you try the lid, and whether it is one you can open. A lock that only announces itself by refusing you is an answer arriving after the question.

Only the owner (or an op) changes the list; anyone who can open the chest can ask who else can. Somebody let in gets the owner's access, breaking included: they can empty it by opening it anyway, so withholding the pickaxe would protect nothing. Unlocking and re-locking starts the list empty.
