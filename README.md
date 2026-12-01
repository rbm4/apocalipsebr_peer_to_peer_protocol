# ApocalipseBR Peer-to-Peer Protocol

Experimental Build 42 mod for the ApocalipseBR server. Clients report loaded players every five seconds. The server pairs two clients after reciprocal reports and forwards the introductions through the regular game connection. The Java agent opens the Steam session and checks it every five seconds. The prototype allows one peer per client. Unpatched clients do not advertise a route.

## Setup

Enable `apocalipsebr_peer_to_peer_protocol` on the dedicated server and participating clients, with a compatible ApocalipseBR agent on both. Steam mode is required for the native bridge. The ApocalipseBR launcher provisions the agents. The mod exposes the current route to other client Lua through `ApocBRSteamPeer.getRoute()` (state followed by the authorized peer's Steam ID as a string where available). States are `unavailable`, `connecting`, and `ready`. The mod also exchanges small mod messages over Steam after the route is ready. Vanilla replication remains active.

From the dedicated console or RCON, `servercommand steampeer <online username>` tests the separate client/server Steam channel. The Java agent's server Lua feature must be enabled for that console command.

## Build the Java client mod

Use JDK 25, Maven, and a local original Project Zomboid installation. Clone the patches repo beside this one and use a revision that contains `cloud.apocalipse.pz.api.peer`.

```powershell
$env:PZ_GAME_JAR = 'Z:\SteamLibrary\steamapps\common\ProjectZomboid\projectzomboid.jar'
mvn -f ../apocalipsebr-zomboid-patches/pom.xml "-Dpz.game.jar=$env:PZ_GAME_JAR" install
mvn initialize
mvn verify
```

Install the matching `apocbr-agent` snapshot, then initialize the local game classpath before the first build. `mvn verify` stages the mod JAR at `apocalipsebr_peer_to_peer_protocol/42/media/java/client/apocbr-peer-protocol.jar` for PZStudio and Workshop packaging. Use ZombieBuddy to load the client JAR alongside the matching patches agent. Lua continues to handle discovery and pairing.

The peer mod detects the installed game through Steam, including secondary libraries, and stages its JAR under the ignored `.local-game/` directory. For a custom installation, set `PZ_GAME_JAR` or pass `-Dpz.game.jar=<path>` to Maven. The peer mod uses the installed JAR regardless of its game version. The patches agent has its own game-build compatibility requirements.

On a fresh VS Code checkout, run **Find installed Project Zomboid** from **Tasks: Run Task** (or run `mvn initialize`) to add the game JAR to Maven's classpath. Reload the Java project if VS Code has already imported it. Maven can import the mod before game discovery because it only adds the local game dependency once the JAR is staged.

After a game update, run that same task to refresh the staged archive. If the
Java editor still reports unresolved `zombie.*` types, run
**Java: Reload Projects** to refresh the Maven classpath.

Maven's `generate-sources` phase decompiles the installed game's `zombie` package into the ignored `decompiled/` directory. The subdirectory is keyed by decompiler version and original JAR hash, so later builds reuse the result. The first run allows the decompiler a 4 GiB heap, configurable with `-Dpz.decompile.heap`.

## Solo sync stream check

Run `servercommand steampeerstream <online username>` in the dedicated console or over RCON. The server sends the invitation through the game connection, then both ends confirm and arm the stream over Steam. With matching agents and the Java mod loaded, walk near zombies owned by that client while the stream is armed. The server continues logging player predictions and prints a separate zombie summary with batches, records, unique IDs, payload bytes, and invalid batches. The diagnostic reads the zombie records for measurement and leaves world state to vanilla.

The client accepts invitations from the Steam server identity resolved from its current connection. If the native connection cannot resolve it, pin the trusted server's advertised Steam ID at client launch with `-Dapocbr.steamPeer.streamServerId=<SteamID64>`. The mod never needs to pass a destination to `sendLatest`. The test temporarily uses the existing client payload worker and restores the nearby route after expiry.

## Client message API

Call `ApocBRSteamPeer.sendLatest(command, payload)` with a namespaced command and a string payload of at most 384 UTF-8 bytes. It returns `queued`, `no_ready_peer`, `invalid_payload`, or `busy`. Queued means accepted for transmission. New payloads replace unsent ones for the same command, and unreliable messages can be lost.

Subscribe to `Events.OnApocBRSteamPeerMessage` for `(command, payload, senderSteamId, senderOnlineId)`. The agent dispatches text messages through this event on the game thread.

On a ready nearby route, the agent captures the local on-foot player's vanilla `Prediction.write` bytes and locomotion flags on the same game tick, at up to 10 Hz. The Java mod calls `sendPlayerPosition` on the shared client peer worker. Routes that negotiate V2 send `player.positionV2` with the prediction and a byte for deferred movement, running, sprinting, and sneaking. Each message contains the full snapshot, so the next idle update can recover a dropped stop update. Older routes and the dedicated stream use `player.positionV1`. Binary-capable routes carry raw bytes and text-only routes use ASCII hex. The receiving agent applies the same-square target after processing queued vanilla network actions and uses the fresh locomotion flags for ordinary movement animation.

### Compact commands for other mods

Mods using compact commands should add `\apocalipsebr_bplib` and `\apocalipsebr_peer_to_peer_protocol` to their `mod.info` dependencies. Require `ApocBRSteamPeer/Commands` and register your schema once when your mod loads. Use the same namespaced name, case-sensitive ASCII letter, and field order on both peers. The letter is the command passed to the Steam bridge. Coordinate letter assignments across mods. If a schema changes incompatibly, give it a new letter.

```lua
local Commands = require "ApocBRSteamPeer/Commands"

assert(Commands.register("example.positionV1", "E", {
    { name = "x", width = 6 },
    { name = "velocity", width = 2, signed = true },
}))

local code, payload = Commands.pack("example.positionV1", { x = 1200, velocity = -3 })
if code then ApocBRSteamPeer.sendLatest(code, payload) end

-- In your receive handler, pass the event's command and payload to Commands.unpack.
-- This sample decodes to "example.positionV1" and { x = 1200, velocity = -3 }.
local name, body = Commands.unpack("E", "0004B0FD")
```

The registry uses BPLib's fixed-width ASCII hex codec and caps the encoded body at 384 ASCII bytes for the Steam bridge. Each field is an integer with a width of one to six hex digits. Fields are unsigned by default. Signed fields use two's complement. Supply any quantization in your own mod before packing. Registration rejects duplicate names or letters, and packing and unpacking return `nil, reason` on failure. To use the codec directly, require `ApocalipseBR_BPLib_Hex`.

## Debug logging

The **ApocalipseBR Peer-to-Peer** sandbox page has independent switches for discovery reports, server pairing, Steam route status, and the dedicated server probe. All four default to enabled. These switches control the mod's Lua logs. Native Java diagnostics are separate.

## Server integration workflow

Pushes to master run the **Steam peer server integration** workflow against Workshop item `3847446314`. Manual runs can select `checkout` to build and stage the client JAR and Lua files from the selected revision. For `checkout`, select a `patches_ref` that includes the Java peer API. The workflow uses the patches project's isolated dedicated server harness and fails if the mod doesn't register its Lua listener or if `steampeerstream` reaches Java via the console fallback. The fixture runs without Steam authentication. Use two Steam clients with the built JAR and matching agent to verify the Java listener in a live peer session.

## Projects

- [ApocalipseBR Zomboid Patches](https://github.com/rbm4/apocalipsebr-zomboid-patches)
- [ZombieBuddy](https://github.com/ApocalipseBr/ZombieBuddy)
- [ApocalipseBR Launcher](https://github.com/rbm4/apocalipse-wow-launcher)

