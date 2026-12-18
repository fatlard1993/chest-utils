# Sorting and the hotbar lock

## Sorting

Sorting a pack is opinionated, so here is the opinion.

**Order comes from the creative menu.** Not alphabetical, not by registry id: the same order the game already teaches you when you scroll a creative tab, taken from the tabs themselves at server start. Stone lands next to cobblestone because that is where the game has always put it. Ties fall back to the item's id, then to the larger stack. One exception: the bow is lifted to the head of the tools, because Combat files it behind every sword, axe and trident, and a bow is something you reach for without looking.

**The hotbar is not storage.** It is a set of controls: which key the pickaxe is under was decided once and is now reached for without looking. So sorting never files it away with the rows above; it either lays the hotbar out by a fixed rule or keeps the one you made, as the hotbar lock below decides. Either way it refills it: the half-empty stack of torches in slot three simply becomes a full one. Positions are yours; quantities are the chore.

## The hotbar lock

Just off the right edge of your own inventory screen, level with the hotbar, is a star, and it is a switch. It says which of two things sorting does to your hotbar. The same switch is "Hotbar lock" in the mods menu, off to begin with.

**☆ Unlocked.** Every sort lays the hotbar out by one rule: your best tools from the left in the order a hand reaches for them (bow, sword, pickaxe, axe, shovel, hoe), with missing ones sliding left so there are no holes, then torches, and your best food at the far end where a mis-scroll mid-fight will not put dinner in your hand. The bow leads because it is the one tool whose moment is chosen for you (a creeper closing, a skeleton across a ravine), and fumbling to it is the only fumble that costs hearts.

**★ Locked.** Sorting keeps the arrangement you have and only fills it. Whatever is in a slot says what that slot is *for*: a slot holding a pickaxe is a pickaxe slot and gets the best pickaxe you own when it empties, so an upgrade lands under the key your hand already knows. A slot holding torches is pinned to torches exactly, and will never decide that cobblestone is close enough. Food is a role rather than an item, so running out of cooked beef and carrying bread still fills the food slot.

A locked hotbar is still an ordinary hotbar. Drag things about, swap them, drop them, exactly as vanilla: the new arrangement is read back within the tick and becomes what the lock means from then on. The lock is not a thing that stops you; it is only the difference between sorting filling your hotbar and sorting rebuilding it.

Nothing is ever moved *out* of a locked hotbar, and armour and offhand are never touched by a sort at all.

`/hotbar` says what each slot is currently held for.
