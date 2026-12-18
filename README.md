# Ai Citizens

Record what you do in Minecraft, let AI generalize it into a reusable behavior, and grow
persistent AI citizens that do the same work with variations. Citizens are **real server-side
players** joined through a local stub connection: they appear in the tab list, are ticked like
normal players and survive server restarts.

Minecraft **1.12.2** / Forge **14.23.5.2838** / Java 8.

## Quick start

```
/aic record start digging stone at the quarry behind my house
   ... play normally: walk there, mine, pick items up, walk back ...
/aic record stop
/aic generalize <recording-id> dug stone at the quarry behind my house
/aic spawn <profile-id>
```

The first citizen joins as a player named something like `Tom12` and starts working the
generalized routine. With no AI key configured, a deterministic local generalizer still builds
an executable profile from the recording, so the loop always works.

## What actually happens

1. **Record** - Forge events capture block breaks, drops, placements, interactions, attacks,
   item/XP pickups, and compressed movement samples. On stop, a bounded block snapshot around
   the player is saved. Everything is JSON under `<world>/aicitizens/recordings/<id>/`.
2. **Generalize** - the recording is compressed into a timeline, work area, target blocks and
   path, then combined with your description and the world snapshot. The model returns a
   constrained JSON **behavior profile** (regions, goals, variation, natural name pool).
   The profile is repaired, validated and saved under `<world>/aicitizens/profiles/`.
   No AI endpoint? `LocalGeneralizer` derives the same schema from the recording alone.
3. **Spawn** - a citizen is created as an `EntityPlayerMP` with a stub
   `NetworkManager`/`NetHandlerPlayServer` and joined through
   `PlayerList.initializeConnectionToPlayer`, which creates the real tab-list entry.
4. **Execute** - a deterministic state machine navigates to the work region, finds matching
   blocks, mines them through `PlayerInteractionManager.tryHarvestBlock` (vanilla drops and
   tool rules), walks over drops so vanilla pickup applies, returns home and repeats. A
   persisted seed drives bounded variation: different targets, jittered stand points, pauses
   and work amounts. The LLM never drives individual actions.
5. **Persist** - `<world>/aicitizens/citizens.json` stores each citizen's identity, profile,
   seed and skin property. They are restored on server start.

## Commands

Permission level is configurable (default 2, i.e. server operators).

| Command | Description |
| --- | --- |
| `/aic record start [description]` | Start recording your actions |
| `/aic record stop` | Stop and save the recording |
| `/aic record status` | Show whether you are recording |
| `/aic recordings` | List saved recordings |
| `/aic generalize <recording> [description]` | Build a behavior profile (AI or local fallback) |
| `/aic profiles` | List behavior profiles |
| `/aic spawn <profile> [name]` | Spawn a citizen running a profile |
| `/aic citizens` | Show active citizens and their states |
| `/aic stop <name>` | Stop one citizen |
| `/aic stopall` | Stop all citizens |
| `/aic config` | Show endpoint, model, key presence, variation, citizen count |
| `/aic config set <apiKey\|baseUrl\|model\|variationMultiplier> <value>` | Edit config in game |
| `/aic selftest` | Run the offline self checks and print the marker |

## Configuration (`config/aicitizens.cfg`)

| Option | Default | Meaning |
| --- | --- | --- |
| `apiKey` | empty | Key for the OpenAI-compatible endpoint. Empty falls back to `AICITIZENS_API_KEY`, `OPENCODE_API_KEY`, `OPENCODE_ZEN_API_KEY`. |
| `baseUrl` | `https://opencode.ai/inference/go/openai/v1` | Any OpenAI-compatible base URL |
| `model` | `subq-savant-1.4-free` | Model id |
| `timeoutSeconds` | 120 | AI request timeout |
| `permissionLevel` | 2 | Required permission for `/aic` |
| `maxCitizens` | 12 | Simultaneous citizen cap |
| `protectRadius` | 8 | Citizens never break blocks this close to a real player |
| `variationMultiplier` | 1.0 | Scales all behavior variation (0 = exact replay) |
| `copyOwnerSkin` | true | Copy the spawning player's skin texture onto the citizen |
| `movementSampleTicks` | 10 | Movement sampling period while recording |
| `snapshotRadius` | 24 | World snapshot horizontal radius |
| `maxRegionVolume` | 4000000 | Largest work region a profile may reference |
| `maxRecordingEvents` | 250000 | Recording event cap |
| `debug` | false | Verbose logging |

Keys are never committed and never echoed back by commands.

## How the "real player" part works

The citizen is a genuine `EntityPlayerMP` with a `GameProfile` (persistent UUID derived from its
name), a stub connection and a play handler that never times out. Joining through the vanilla
player-list path broadcasts the normal `ADD_PLAYER` tab entry; stopping broadcasts `REMOVE_PLAYER`.
Names come from a curated natural-name generator (`Tom12`, `Mia`, `Lucas07`, `Aisha_22`) and AI
suggestions are accepted only if they pass the same naturalness rules - never `copy_`, `bot`,
`npc`, random letters or long digit noise. A skin textures property is copied from the spawning
player when available; otherwise the default skin is used.

## Safety and honest limits

- Work is confined to the profile's bounded regions; oversized regions are rejected.
- No breaking near real players, no containers/machines (tile entities are skipped), no
  unbreakable blocks, no liquids.
- Citizens pause when their area is unloaded; v1 does not force-load chunks.
- The AI can misread intent. Profiles are schema-validated and clamped, but you should review
  what a citizen does; `variationMultiplier=0` replays more faithfully.
- Visual tab-list/skin rendering needs a real client; CI proves the server-side player-list
  entry plus mining/pickup in the live server probe.
- v1 focuses on mining, collecting, returning home, patrol and basic placing. Crafting,
  combat, trading and arbitrary modded machines are intentionally later.
- Citizens are server-side; client-only visuals (JEI, shaders, ...) do not apply to them.

## Building and testing

All builds, tests and launcher runs happen in **GitHub Actions** (see `.github/workflows/`):

- `build.yml` - `gradle build` on Java 8 / Gradle 4.9 (compile + JUnit), jar artifact.
- `runtime-test.yml` - headless 1.12.2 Forge launcher boot with the mod staged, asserting the
  `AICITIZENS_TEST_RESULT: PASS` self-test marker.

Unit tests cover the pure logic (name naturalness, recording summarization, profile
repair/validation, AI reply parsing, seeded variation) and run without a Minecraft runtime.

### Verified in CI

- **build** - compiles the mod and runs the JUnit suite.
- **runtime-test** - boots the real 1.12.2 Forge launcher with the mod staged and asserts
  `AICITIZENS_TEST_RESULT: PASS` from the offline self-test.
- **server-test** - boots a dedicated dev server with the live probe enabled and asserts
  `AICITIZENS_SERVER_TEST_RESULT: PASS`, which means:
  - `Tom12` joined the server player list (the source of the tab-list entry),
  - the citizen mined a placed stone block through the vanilla interaction path,
  - the citizen picked up a dropped item through vanilla collision,
  - those same actions were captured by the recorder, summarized, and generalized into a
    valid behavior profile.

AI generalization itself needs a configured endpoint/key, so CI exercises its parsing and
validation logic rather than a live model call.

## Inspirations

Built in the same workspace style as the author's earlier 1.12.2 mods **AI Task** (in-game LLM
agent) and **AiPlayers** (in-server player bots) - the fake-player join path and AI plumbing are
proven there.

## License

MIT
