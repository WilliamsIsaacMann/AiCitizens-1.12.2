# Ai Citizens

Record what you do in Minecraft, let AI generalize it into a reusable behavior, grow
persistent AI citizens that do the same work with variations, **buy spawn eggs with
in-game money**, program citizens with natural-language AI or script commands, and type
`$pos` in chat to insert your coordinates. Citizens are **real server-side players**
joined through a local stub connection: they appear in the tab list, are ticked like
normal players and survive server restarts.

Minecraft **1.12.2** / Forge **14.23.5.2838** / Java 8. Default AI model: **OpenCode Go
`beam-contributor`** (free) - the same default as AI Task 1.1.2.

## Quick start

### Buy and spawn a citizen with money
```
/aic money                      # show your balance (uses the Shop mod economy when installed)
/aic buy egg [count]            # buy Citizen Spawn Egg(s) with money (also listed in /shop)
```
Hold the **Citizen Spawn Egg** and right-click a block: a citizen spawns at that exact
spot, and **its personal spawn point is that spot** (it returns there on death and after
server restarts). The egg copies your skin and costs money - 6000 by default (Shop's
"spawn_egg" price rule applies automatically).

### Program the citizen with AI
```
/aic ai Tom12 dig from 10 64 20 to 20 64 30
@Tom12 I want you to dig from $pos to 30 64 40
```
Typing `$pos` and pressing **space** in chat automatically replaces `$pos` with your
current block coordinates (`x y z`). The AI programmer turns your instruction into real
citizen commands (see below) and feeds each command's result back to the model until the
task is finished.

### Script commands directly
```
/aic script Tom12 say hello; walk 12 64 20; digfromto 10 64 20 10 64 24 minecraft:stone
/aic halt Tom12
```

### Recording workflow (original feature, unchanged)
```
/aic record start digging stone at the quarry behind my house
   ... play normally: walk there, mine, pick items up, walk back ...
/aic record stop
/aic generalize <recording-id> dug stone at the quarry behind my house
/aic spawn <profile-id>
```

## AI model default (beam-contributor)

Both Ai Citizens and AI Task default to the **free OpenCode Go model `beam-contributor`**
(`provider=opencode-go`, endpoint `https://opencode.ai/inference/go/openai/v1`, env
`OPENCODE_API_KEY`). Old configs stored `subq-savant-1.4-free` and the old explicit Go URL;
on load those are migrated to `beam-contributor` with an empty `baseUrl` (the provider
preset supplies the URL). The key resolves from `config/aicitizens.cfg`, then
`AICITIZENS_API_KEY` / `OPENCODE_API_KEY` / `OPENCODE_ZEN_API_KEY`, then the local
opencode account file, then the public free tier. Keys are never logged, committed or
echoed by commands.

## Citizen commands (scripts and AI tools)

Every line is one command; scripts separate commands with `;`. Commands execute once per
server tick through the citizen's script runner, and their result text is returned to the
AI programmer (`TOOL RESULT: ...`).

| Command | What it does |
| --- | --- |
| `walk <x> <y> <z>` | Walk (and jump/walk back) to the coordinates |
| `digfromto <x1> <y1> <z1> <x2> <y2> <z2> [block]` | Mine every matching block in the box (walks to each, selects the best tool, collects drops); aliases `digbox`, `mine`, `digarea` |
| `dig <x> <y> <z>` | Mine one block |
| `place <x> <y> <z> [block]` | Place a matching block from the inventory |
| `collect` | Walk to nearby dropped items so vanilla pickup grabs them |
| `inventory` / `inv` | List the citizen's inventory, held slot and item ids |
| `besttool <block>` / `selecttool` | Pick and equip the fastest tool in the inventory for that block |
| `say <message>` / `chat` | Send a chat message as the citizen |
| `pos` / `status` | Report the citizen's position / current state |
| `wait <ticks>` | Pause the script for N ticks |
| `stop` / `halt` | Clear the current task and queued commands |
| `script <cmd1>; <cmd2>; ...` | Queue several commands (also usable inside AI replies) |

## Commands

Permission level is configurable (default **0** - any player; `/aic money give` still
requires permission level 2).

| Command | Description |
| --- | --- |
| `/aic buy egg [count]` | Buy Citizen Spawn Eggs with money |
| `/aic money [give <player> <amount>]` | Show your balance / give money (op) |
| `/aic ai <citizen> <instruction...>` | Program a citizen with the AI agent (aliases `program`, `tell`, `ask`) |
| `/aic script <citizen> <cmd1>; <cmd2>` | Queue script commands on a citizen |
| `/aic halt <citizen>` | Clear the citizen's current task and script queue |
| `/aic record start [description]` | Start recording your actions |
| `/aic record stop` | Stop and save the recording |
| `/aic record status` | Show whether you are recording |
| `/aic recordings` | List saved recordings |
| `/aic generalize <recording> [description]` | Build a behavior profile (AI or local fallback) |
| `/aic profiles` | List behavior profiles |
| `/aic spawn <profile> [name]` | Spawn a citizen running a profile at its profile home |
| `/aic citizens` | Show active citizens and their states |
| `/aic stop <name>` | Stop one citizen |
| `/aic stopall` | Stop all citizens |
| `/aic config` | Show endpoint, model, key presence, variation, citizen count, egg price |
| `/aic config set <apiKey\|provider\|baseUrl\|model\|reasoningEffort\|variationMultiplier> <value>` | Edit config in game |
| `/aic model [id]` / `/aic endpoint [provider\|url]` | Shortcuts for model/provider |
| `/aic selftest` | Run the offline self checks and print the marker |

Chat shortcut: start a message with `@<citizen> <instruction>` to program that citizen
with AI without typing a command. `$pos` followed by space is replaced with your current
block coordinates while typing (and bare `$pos` is expanded at send time as a fallback).

## Economy

- If the **Shop** mod is installed, Ai Citizens uses its `EconomyData` wallet and price
  engine: `/aic buy egg` deducts from the Shop balance and `/shop` lists the
  `aicitizens:citizen_spawn_egg` item (Shop's `spawn_egg` price rule applies, 6000 by
  default).
- Without Shop, a JSON fallback wallet lives at `<world>/aicitizens/economy.json` with
  `startingMoney` (10000) and the `spawnEggPrice` config (6000).

## Configuration (`config/aicitizens.cfg`)

| Option | Default | Meaning |
| --- | --- | --- |
| `apiKey` | empty | Key for the endpoint. Falls back to `AICITIZENS_API_KEY`, `OPENCODE_API_KEY`, `OPENCODE_ZEN_API_KEY`, the local opencode account, then public tier. |
| `provider` | `opencode-go` | Provider preset id (see `/aic endpoint` tab completion) or `custom` |
| `baseUrl` | empty | Override URL; empty uses the provider preset (`https://opencode.ai/inference/go/openai/v1` for opencode-go) |
| `model` | `beam-contributor` | Model id; old `subq-savant-1.4-free` configs migrate automatically |
| `reasoningEffort` | `high` | `reasoning_effort` value sent when the endpoint supports it (dropped on HTTP 400) |
| `timeoutSeconds` | 120 | AI request timeout |
| `permissionLevel` | 0 | Required permission for `/aic` |
| `maxPromptLength` | 8000 | Longest chat/AI prompt accepted |
| `maxCitizens` | 12 | Simultaneous citizen cap |
| `protectRadius` | 8 | Autonomous profile citizens never break blocks this close to a real player |
| `variationMultiplier` | 1.0 | Scales all behavior variation (0 = exact replay) |
| `copyOwnerSkin` | true | Copy the spawning player's skin texture onto the citizen |
| `movementSampleTicks` | 10 | Movement sampling period while recording |
| `snapshotRadius` | 24 | World snapshot horizontal radius |
| `maxRegionVolume` | 4000000 | Largest work region a profile may reference |
| `maxRecordingEvents` | 250000 | Recording event cap |
| `aiMaxSteps` | 30 | Max model turns for one `/aic ai` instruction (0 = unlimited) |
| `aiTaskTimeoutSeconds` | 180 | How long the AI waits for one citizen command |
| `showToolResults` | false | Show each command result to the player after the AI runs it |
| `spawnEggPrice` | 6000 | Egg price in the built-in wallet (Shop's price engine decides when Shop is installed) |
| `startingMoney` | 10000 | Starting balance in the built-in wallet |
| `maxScriptDigVolume` | 64000 | Largest box one `digfromto`/`dig` command may cover |
| `debug` | false | Verbose logging |

## Spawn point and persistence

A spawn-egg citizen is created with an explicit personal spawn point: the block it was
spawned on (dimension, x, y, z). That point is stored on the citizen, written into the
roster `<world>/aicitizens/citizens.json`, and also set on the vanilla player entity
(`setSpawnPoint` / `setSpawnDimension`). When the citizen dies it respawns after 5 seconds
at that exact point; when the server restarts the roster restores it there. Its idle egg
profile has `home` = spawn point so it waits at its spawn location.

## What actually happens

1. **Record** - Forge events capture block breaks, drops, placements, interactions, attacks,
   item/XP pickups, and compressed movement samples. On stop, a bounded block snapshot around
   the player is saved. Everything is JSON under `<world>/aicitizens/recordings/<id>/`.
2. **Generalize** - the recording is compressed into a timeline, work area, target blocks and
   path, then combined with your description and the world snapshot. The model returns a
   constrained JSON **behavior profile** (regions, goals, variation, natural name pool).
   The profile is repaired, validated and saved under `<world>/aicitizens/profiles/`.
   The AI client now uses the `beam-contributor` default; `LocalGeneralizer` still works
   with no endpoint configured.
3. **Spawn** - a citizen is created as an `EntityPlayerMP` with a stub
   `NetworkManager`/`NetHandlerPlayServer` and joined through
   `PlayerList.initializeConnectionToPlayer`, which creates the real tab-list entry.
4. **Execute** - script tasks (from `/aic script` or the AI programmer) run first in a
   per-citizen FIFO queue while profile goals are paused; otherwise the deterministic
   profile state machine navigates to its work region, mines through
   `PlayerInteractionManager.tryHarvestBlock`, walks over drops for vanilla pickup, returns
   home and repeats. A persisted seed drives bounded variation.
5. **Persist** - `<world>/aicitizens/citizens.json` stores each citizen's identity, profile,
   seed, skin property, owner and explicit spawn point. They are restored on server start.

## Safety and honest limits

- Autonomous profile work is confined to the profile's bounded regions and respects
  `protectRadius` near real players. Explicit `/aic ai` / `/aic script` commands may work
  near players (that's the point of "dig from here to here").
- Scripted digging skips containers/machines (tile entities), unbreakable blocks and
  liquids; `digfromto` boxes are capped by `maxScriptDigVolume`.
- The AI can misread intent; watch what a citizen is doing and use `/aic halt <name>` to
  stop it.
- `$pos` expansion needs the mod on the client for the live typing replacement; on a
  vanilla client the server-side fallback still expands a literal `$pos` in
  `/aic ai` / `/aic script` / `@name` messages.
- Visual tab-list/skin rendering needs a real client; CI proves the server-side
  player-list entry, mining, pickup, egg spawn point, economy fallback, script commands
  and respawn in a live dedicated server probe.
- Citizens are server-side; client-only visuals (JEI, shaders, ...) do not apply to them.

## Building and testing

All builds, tests and launcher runs happen in **GitHub Actions** (see `.github/workflows/`):

- `build.yml` - `gradle build` on Java 8 / Gradle 4.9 (compile + JUnit), jar artifact.
- `runtime-test.yml` - headless 1.12.2 Forge launcher boot with the mod staged, asserting
  the `AICITIZENS_TEST_RESULT: PASS` self-test marker.
- `server-test.yml` - dedicated dev server running the live probe and asserting
  `AICITIZENS_SERVER_TEST_RESULT: PASS`.

JUnit tests cover name naturalness, recording summarization, profile repair/validation,
AI reply parsing, seeded variation, `$pos` expansion, script parsing/filters and the
`beam-contributor` defaults.

The live server probe verifies:
- `Tom12` joined the player list, mined through vanilla interaction, picked up a drop,
  and that recording -> summary -> generalization still works;
- the spawn egg is registered and listed in the item registry;
- the fallback wallet add/subtract/insufficient-funds path and positive egg price;
- spawning from the egg creates a natural-named idle citizen at the clicked block, owned
  by the player, with vanilla `setSpawnPoint` set to that block;
- `inventory` lists the tools/blocks, `besttool minecraft:stone` equips the diamond
  pickaxe, `say` reports, `walk` reaches the target, `digfromto` mines two stone blocks,
  `place` puts dirt down, `script ...; ...` runs queued steps, `stop` clears tasks;
- after killing the citizen it respawns at its stored personal spawn point with the same
  name/owner.

## Inspirations

Built in the same workspace style as the author's earlier 1.12.2 mods **AI Task** (in-game
LLM agent, now also defaulting to `beam-contributor`) and **AiPlayers** (in-server player
bots) - the fake-player join path and AI plumbing are proven there.

## License

MIT
