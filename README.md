# Player Bot Manager

A Fabric mod for Minecraft Java Edition **26.4**. Spawn player-like AI bots, give them skins, armor and weapons, and command them. Press **Right Shift** in game.

## Install

1. You need Minecraft **Java Edition 26.4** (not Bedrock).
2. Install **Fabric Loader 0.20.1 or newer** for 26.4: https://fabricmc.net/use/installer/
3. Download **Fabric API for 26.4** (tested with 0.169.3+26.4): https://modrinth.com/mod/fabric-api/versions
4. Open your mods folder:
   - Windows: press `Win + R`, type `%appdata%\.minecraft\mods`, press Enter (create `mods` if it is missing)
   - Mac: `~/Library/Application Support/minecraft/mods`
   - Linux: `~/.minecraft/mods`
5. Put **both** files in it: the Fabric API jar and `player-bot-manager-1.12.0.jar`.
6. In the launcher pick the Fabric 26.4 profile, press Play, open a world, press **Right Shift**.

## Command wheel

Hold **R**, move the mouse to **Follow**, **Attack**, **Stay** or **Guard**, and let go. The order goes to all your bots. Attack uses the mob or player you are looking at, Guard uses the spot you are standing on. Let go in the middle to cancel. The key can be changed in Options > Controls.

## The menu

The game keeps running while the menu is open. Close it with the red X or Esc. The key can be changed in Options > Controls.

### Home
All your bots, with face, name, health and status. Search by name, scroll if there are many.
- **+ Spawn bot** creates a bot next to you.
- **Tick boxes** (top right of each bot card): tick some bots, then use the Follow / Stay / Guard / Attack buttons above the list, or the R wheel, to order just those. With none ticked, orders go to all bots. **All / None** ticks everything.
- **Chat messages**: "Nova killed Zombie" and "Titan died" appear in chat. Switch off in Settings.
- **Delete all** removes all your bots (click twice to confirm).
- On each bot: **Follow ON/OFF**, **Anger ON/OFF**, **Items** (inventory), **Edit** (customize), **Delete** (click twice). Items of a deleted bot are given back.

### Customize
Pick a bot with `<` `>`.
- **Username**: type a name, press Rename.
- **Skin**: paste a direct link to a 64x64 PNG and press Use URL, or put a PNG in `config/botmanager/skins`, choose it and press Use file. Slim arms switches to the Alex model.
- **Color**: red/green/blue sliders. Used for the outline.
- **Appearance**: name tag, colored outline, glowing, particles, size.
- **Attributes**: max health, speed, base damage, detection range.

### Inventory
- **Open inventory** shows the bot's armor, hands and 36 slots next to yours. Drag, shift-click and split stacks like a chest.
- **Weapon**: Auto, Manual (keeps what you put in its hand), or prefer Sword / Axe / Bow / Crossbow / Trident.
- **Armor and pickup**: auto-equip better armor, auto pickup, what to pick up, pickup radius.

### AI
- **Follow me** switch: on = the bot follows you. Off = it stays where it is and only goes after enemies.
- **Bridge and build up with blocks**: put blocks (cobblestone, dirt, planks...) in the bot's inventory. Over a gap or up to a ledge, the bot bridges or pillars up to reach you (Follow me on) or its enemy (any time). It never uses ores or valuable blocks.
- **Commands**: Follow me, Stay here, Come to me, Guard location, Start/Stop patrol, Add patrol point, Clear points, Attack target, Stop attacking, Teleport to me, Sit, Stand, Ride animal, Get off.
  Guard and Add patrol point use the block you are standing on. Attack target uses the mob you are looking at.
- **Formation**: None, Line, Circle or V shape, for all your bots that are following you.
- **Abilities**: Medic, Loot collector, Smart food, Sleep in a bed at night, Act like a player (sprint-jump, crouch when you crouch).
- **Death and respawn**: on/off, next to you or at a saved spot, keep items.
- **Statistics**: kills, deaths, damage dealt and received, time alive, health.

### Combat
- **Passive**: does not look for fights.
- **Defensive**: attacks what attacks you or the bot.
- **Aggressive**: attacks hostile mobs in range.
- **Bodyguard**: protects you and your other bots first.
- **Anger**: goes after whoever hurt you, in any mode.

**PvP skill**: Easy (slow swings, no shield), Normal, Pro (circles you, jumps for critical hits). Bots hold a totem of undying when low and use it when a hit would kill them. With ender pearls they throw one at an enemy that is far away. Against flying enemies they switch to a bow if they have one and arrows.

Bots never target their owner or friendly bots. When several enemies attack you, your bots split up between them. **Retreat when health is below 25%** is **off by default** and can be switched on for each bot (AI tab; bots from older versions are switched off once).

**Jobs (1.5.0):** in the AI tab pick *Chop wood* (needs an axe), *Mine* (pickaxe; ores first, then stone it can reach) or *Farm* (harvests ripe wheat, carrots, potatoes, beetroot and replants). The bot works within the chosen radius around the spot where you picked the job, keeps what it collects, and needs the behavior Idle (picking a job sets it).

### Admin
Type a player's name, then:
- **Add to hate**: your bots attack that player as soon as they see them (within detection range).
- **Add to safe**: if that player hits you, your bots hold back. They only fight back after 3 hits within 10 seconds.

Each name has an ON/OFF switch and a Remove button. Bots can't attack players in Creative or Spectator.

### Teams
Type a name and press Create team. Select the team to set its color, friendly fire, cooperation, a combat mode for the whole team, and which bots are in it.

### Presets
- **Save preset** stores the selected bot with its settings, armor, weapons and items.
- A saved preset can be spawned as a new bot, loaded onto a bot, deleted, or exported to the clipboard. **Import preset from clipboard** reads one back.
- **Duplicate this bot** makes a copy.

### Settings
Bot limit, defaults for new bots, respawn delay, autosave, how often the AI thinks (raise it if you lag), switches for each AI system, name tags, outlines and glow.

## NULL mode (new in 1.3.0)
Open the **NULL** tab and press **Spawn NULL army (35)**. You get 35 black-skinned soldiers with corrupted names (like `21AXN2KD`), led by President `SpokeIsHere`, in a team called NULL where you are the leader, plus an enchanted **Totem of NULL** (vanishing curse). Hold it in a hand. When it pops (you take a deadly hit), every NULL soldier dies for good and all their gear scatters. Soldiers killed one by one also stay dead. "Get another Totem" gives a new one while the army lives.
Ranks: President Spoke (gold trim), the commander `_________` (mace, quartz trim), `____X____`/`____Y____`/`____Z____` (quartz trim), Generals (every 10th soldier, long names like `_9eKbKoC7tiq_`, redstone trim), then soldiers (netherite trim). Soldiers raise their shield against close enemies and archers, eat an enchanted golden apple when badly hurt (even in melee) and throw ender pearls at enemies 6+ blocks away. **Lead** = follow in a V and attack, **Hold** = ring around you and only defend. Tested with two players' armies at once (mock players, not two real clients).
From the Unstable SMP wiki: the NULL faction, its leaders (JamatoP, now SpokeIsHere), the blanked names `_________`, `____X____`, `____Y____`, `____Z____`, and the Totem of NULL. Made up here: 35 soldiers, random names, pitch-black skin (no eyes), fully enchanted netherite gear, a Null-pattern shield, 16 ender pearls, 16 enchanted golden apples (all free items). The wiki did not confirm real soldier names.

## PvP (new in 1.7.0)
The **PvP** tab has two pages.
- **NULL raid:** *Spawn NULL to fight me* sends 1 to 35 NULL soldiers (slider) from 22 to 32 blocks away to hunt **you**. Spoke leads them. They throw ender pearls, raise shields, eat enchanted golden apples, **build up with blocks** if you are high and **tunnel with a pickaxe** (down or through rock) if you are underground. The commander `_________` wears an **elytra**, rockets up about 20 blocks above you, glides over and **dives with the mace**. Soldiers killed in PvP stay dead and drop their gear. *Remove all enemies* clears the raid without loot. Your own bots fight the enemies for you. In Creative you can't be hurt, so test in Survival.
- **Single bot PvP:** the *How many bots* slider sets the count. *Ticked bots fight me* turns the bots you ticked on Home (or all) into enemies, after you gave them armor and tools in the Inventory tab; *Make them friends again* reverses it. The **fighter database**: pick a bot, type a name, *Save as fighter* (settings, armor, tools and items are kept in `config/botmanager/fighters`). Each fighter has **Fight me** (spawns that many copies as enemies), **Dupe (ally)** (copies as your allies) and **Delete**. Fighters keep their items, so spawning copies creates those items again.
Limits: digging only goes down or sideways (not up through rock), the elytra combo needs 20 free blocks above the commander and rockets, and nothing here has been tested with two real players on a server.

## Appearance (new in 1.6.0)
Settings tab, top section: six color themes (Violet, Ocean, Emerald, Crimson, Sunset, Mono), three styles (Dark, Midnight, Slate), window size (Small, Normal, Large), panel opacity, how much the game behind is darkened, corner roundness, animations on or off, and Reset. It only changes how the menu looks, applies instantly and is saved in `config/botmanager/appearance.json`. Tested by clicking the buttons in the real game.

## Configuration files

Everything can be changed from the Settings tab. The files are in your Minecraft folder:

| What | Where |
|---|---|
| Settings | `config/botmanager/config.json` |
| Skin PNGs | `config/botmanager/skins/` |
| Presets | `config/botmanager/presets/` |
| Bots and teams | saved inside each world |

`config.json` values: `maxBots` (1-200), `detectionRange` (4-64), `followDistance` (2-32), `pickupRadius` (1-32), `respawnDelaySeconds` (0-600), `autoSave`, `autoSaveSeconds` (15-3600), `aiInterval` (2-60 ticks), `aiCombat`, `aiMovement`, `aiPickup`, `aiFood`, `nameTags`, `highlights`, `allowTeleport`. Edit it while the game is closed.

## What was tested

On real Minecraft 26.4 with Fabric Loader 0.20.1 and Fabric API 0.169.3+26.4, using automated tests (see `src/gametest`).

- Spawning, unique names, bot limit, ownership
- Armor of every vanilla material and the turtle shell: auto-equip, upgrades, protection, durability
- Sword, axe, bow, crossbow, trident, shield
- Passive, defensive, bodyguard behavior, anger, retreating, friendly-fire rules
- Follow, stay, come, patrol, guard, sit/stand, attack/stop, teleport
- Going around a wall, jumping up a block, sprinting, avoiding lava in pathfinding
- Inventory shift-click, splitting and restacking; auto pickup; loot collector
- Eating, not wasting food, medic, riding a saddled pig, sleeping in a bed
- Death and respawn, with and without keeping items
- Teams; saving, loading, duplicating and deleting presets
- Enchanted, renamed and damaged items surviving a save
- Skins from a PNG file and from a URL
- In the real game client: Right Shift opens the menu, every tab draws, mouse clicks on Spawn, Follow, Anger, Items and Delete all work
- Closing a world and opening it again: all bots back with gear and settings, no duplicates
- 50 bots at once ran in the test world
- New in 1.1: retreat switch, splitting between attackers, hate and safe players (with simulated players), line/circle/V formations, the command wheel with the real R key, sprint-jumping, crouching with the owner, eating with food in hand

New in 1.2 (tested): bridging a gap to the owner, bridging to an enemy with Follow me off, building up to a high enemy, build switch off places nothing, bow against a flying mob, totem saves a bot, pearl chase, pro crits, and a photo of a real bridge in the game.

## Not tested, and known limitations

- **Multiplayer servers are untested.** The mod was built and tested for singleplayer. Hate and safe players were tested with simulated players, not with a second person over LAN or on a server.
- Not every button and slider was clicked by the automated tests. Many features (teams, presets, combat modes and so on) were tested through the code behind the buttons. Clipboard export/import of presets was not tested end to end.
- No long play session was run, so there is no memory-leak test over hours. The 50-bot run was on a flat test world; lag on your PC will depend on your hardware.
- Skins are loaded by each player's own game. File skins only show on a PC that has that PNG.
- Presets and Duplicate only copy items in Creative mode (survival gets settings only). Jobs are simple: no tunnelling or tree-felling beyond what the bot can reach, and no night/danger handling while working.
- A bot throwing a trident keeps its trident; the thrown one cannot be picked up.
- Bots do not walk through portals. A following bot teleports to you instead.
- A bot that was riding an animal is off it after you reload the world.

## Build it yourself

Needs JDK 25: `./gradlew build`. The jar appears in `build/libs/`.


## Bot mind (1.12.0)

Every bot has its own character and decides how to carry out your commands.

- **Personality**: derived from the bot's id (bravery, aggression, curiosity, sociability, carefulness, alertness). It gives an archetype: Warrior, Scout, Guardian, Tactician or Companion. Shown in the AI tab.
- **Awareness**: every few ticks (less often with many bots) a bot scans its surroundings: enemies, creepers, archers, allies, drops, ledges, whether its owner is under attack. The scan interval grows with the number of loaded bots.
- **Decisions**: a threat ratio (enemy danger against the bot's health, armor, shield and allies, modified by bravery) picks a fighting style: Pressure, Standard, Guarded (shield up earlier, lets enemies come to it next to its owner) or Finish. Urgent enemies (a creeper next to it, an archer shooting) override a distant target. Bots do not chase a lone mob far away from their owner.
- **Reaction time**: a short moment of noticing before engaging, shorter for alert, experienced and Pro bots.
- **Memory** (saved with the world): where it was hurt or died, where it got stuck, which mob types hurt it or lost to it, players who attacked it, areas it explored. Bots act sooner at spots where they got stuck, treat mobs that hurt them as more dangerous, and are warier near where they died.
- **Experience**: Rookie, Regular, Veteran, Elite from kills and time alive. Experienced bots react faster and shoot straighter.
- **Natural behavior** (AI tab, per bot): Off = like before. Calm (default) = looks around at you, enemies and animals, notices when you start moving, keeps a loosely varying follow distance, crouches at ledges. Lively = also wanders around when idle, preferring unseen places and avoiding remembered dangers, hops and fidgets.


## Brain settings and stuck help (1.12.0)

- **AI tab > Brain settings**: every part of the bot's thinking is a per-bot setting: personality traits (automatic or custom), the master "think about the situation" switch, urgent-target switching, hold position when outnumbered, chase limit, learning/memory, shield, fight style (Auto / Pressure / Standard / Guarded), reaction time, eating threshold, look-around, follow-distance variation, noticing when you move, ledge crouching, idle hops, wander radius, circling, critical hops, arrow leading, stepping and sidestepping, occasional sprint hops, helping with what you fight, walking pace, and teleporting as a last resort. "Reset to defaults" and "Copy to all my bots" are at the bottom. Presets save these too.
- **Bot stuck help** (AI tab per bot, and on Home for all bots): when a following bot is stuck or stops making progress toward you, it tries in order: sidestep, ender pearl to you, tunnelling, elytra, building, and only then teleporting (if teleporting is allowed). A Creative owner gives the bot a pickaxe, pearls and blocks for this. Off by default.
- Movement is calmer: bots walk when close, run when far or when you run, and hop only occasionally.
