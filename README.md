# Rain Walker

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/rain-walker"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

**Rain Walker** is a boot enchantment: caught running or falling in the rain, you get a step of ice underfoot, so open ground is a sprint and a drop is a soft landing.

![Steps of ice left in the air in the rain, one under each fall, over a wooded hillside](screenshots/rain-steps.jpg)

## Features

- New enchantment for boots: from the enchanting table, librarian trades, and loot
- Creates a temporary block of ice under your feet while you're in the air and moving down (falling, or the back half of a jump), exposed to open sky, and it's raining where you are
- Prevents fall damage while the ice platform is placed
- Ice disappears after roughly 1-2 seconds and leaves no water behind
- A mob wearing the boots gets the ice too, but only where the `mob_griefing` game rule lets mobs change the world, as with Frost Walker
- Mutually exclusive with Frost Walker and Depth Strider

## Getting one

The enchanting table offers it on boots, among everything else it might offer, a librarian may stock the book among their trades, and it turns up in loot; none of these is a plan.

With [Village Quests](https://github.com/fatlard1993/village-quests) installed, a librarian who trusts you a great deal can be asked what is to be done about all this rain, while it is raining and only then. They have a book for it, for 32 emeralds.

## For server owners

### Village Quests standing

The librarian's question about the rain opens at 60 Village Quests reputation with that village, the low end of what it calls Esteemed.

### Pandorical

Rain Walker runs server-side, beside [Fabric API](https://modrinth.com/mod/fabric-api), and [Pandorical](https://github.com/fatlard1993/pandorical) is required: the server will not load this mod without it. It syncs the enchantment's translations through Pandorical's content sync, and that is the whole of its Pandorical usage; there is no custom UI.

Clients are the optional half, and the stake is only the name. A player on a Pandorical client sees "Rain Walker"; a player on a vanilla client sees the raw translation key. The enchantment works identically either way.

### Development

Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
