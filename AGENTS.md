# AGENTS.md

## What this repository owns

This Project Zomboid Build 42 mod discovers nearby clients, asks the dedicated server to pair them, and exchanges small, time-sensitive updates over Steam. The server owns peer assignment and vanilla gameplay authority. Steam carries the mod's extra messages after an introduction. The built-in consumer uses those messages for small visual position corrections to already loaded remote players.

This repository owns Lua discovery, pairing policy, the public Lua API, and player sync. The sibling repository at `Z:\git\Github\apocalipsebr-zomboid-patches` owns the Java agent, the Lua event registration and native bridge, the Steam wire formats, and the payload worker. Run with the mod enabled on the server and participating clients, compatible agents on both sides, and Steam enabled for live transport. The native transport currently checks for Windows or Linux on x64. The ApocalipseBR launcher provisions the agents.

## Follow a nearby route

1. Client [ApocBRSteamPeer.lua](apocalipsebr_peer_to_peer_protocol/42/media/lua/client/ApocBRSteamPeer.lua) collects up to 64 loaded remote player online IDs every five seconds, nearest first, and triggers `OnApocBRSteamPeerReport`. Java's `SteamPeerProbe.report` sends `ApocBRSteamPeer/visibilityV1` through the normal Project Zomboid client command connection after checking native availability.
2. Server [ApocBRSteamPeer.lua](apocalipsebr_peer_to_peer_protocol/42/media/lua/server/ApocBRSteamPeer.lua) takes the reporting player from `OnClientCommand`, validates and rate-limits the report, and pairs available players with fresh, reciprocal reports. Each player has at most one nearby peer. Existing pairs stay stable while visibility is mutual. The report lease is 15 seconds. The server refreshes grants as reports arrive and revokes a pair when visibility, freshness, or player availability fails.
3. Server Lua triggers `OnApocBRSteamPeerMatch(recipient, peer)`. `SteamPeerRendezvous.match` validates connected player objects, derives the peer's Steam identity, and sends `ApocBRSteamPeer/matchV1` over the normal server command connection. Lua passes `false` for a revocation, which becomes a Steam ID of `"0"` on the wire. Keep SteamID64 values as decimal strings at Lua boundaries. The online ID is the game's short-lived player lookup key.
4. Client `SteamPeerProbe` consumes the grant and emits `routeConnecting`. It uses a dedicated Steam channel for a reliable ping/pong exchange. `SteamPeerExchange` confirms the expected sender and nonce before Java enables the payload route and emits `probeConfirmed`. Lua then logs `Nearby Steam peer ready`. Periodic probes maintain readiness. Grant expiry, a failed route, or disconnect can take it away. The Lua route states are `unavailable`, `connecting`, and `ready`.

Discovery and grants use the existing game connection. Nearby probes and payloads use Steam. Changes to a wire command, event name, event argument order, or identity representation need a check at both ends.

## Lua messages and movement sync

- `ApocBRSteamPeer.getRoute()` returns the state and, when available, the authorized Steam ID string. `ApocBRSteamPeer.sendLatest(command, payload)` queues a string of up to 384 UTF-8 bytes via the agent's `ApocBRSteamPeerNative.sendLatest`. Results are `queued`, `no_ready_peer`, `invalid_payload`, and `busy`. `queued` records local acceptance. The worker keeps the latest pending value per command and sends unreliably. Use this for replaceable snapshots.
- The agent emits `Events.OnApocBRSteamPeerCommand` with `(module, name, senderSteamId)` for route and diagnostic notices. It emits `Events.OnApocBRSteamPeerMessage` with `(command, payload, senderSteamId, senderOnlineId)` on the client game thread after the worker checks the authorized sender, frame, and sequence. The online ID comes from the grant. Keep native payload work off the game thread and Lua and world-object access on it.
- [Capture.lua](apocalipsebr_peer_to_peer_protocol/42/media/lua/client/playerSync/Capture.lua) samples the local on-foot player at up to 10 Hz and sends `player.positionV1` as three comma-separated coordinates. [Apply.lua](apocalipsebr_peer_to_peer_protocol/42/media/lua/client/playerSync/Apply.lua) queues primitive values in the receive callback. [Queue.lua](apocalipsebr_peer_to_peer_protocol/42/media/lua/client/playerSync/Queue.lua) bounds work by count, age, and tick time, and coalesces updates for the same command and player under pressure.
- On tick, `Apply.lua` rechecks the route and target, parses the payload, and applies a bounded correction to the current and predicted X/Y coordinates only when both stay within the same square. Vanilla handles tile and floor transitions, larger position changes, vehicles, and gameplay authority. Keep the receive callback cheap and retain validation at application time because player and route state can change while a job waits.

## Where to work in the Java agent

Read the patches repository's `AGENTS.md` before editing it. Its active implementation is the root Maven Byte Buddy agent targeting the original game JAR. The top-level game-version trees are reference material. Start with `.docs/features/steam-peer-messaging.md` and `src/main/java/cloud/apocalipse/pz/agent/features/steampeer/`.

| File | Responsibility |
| --- | --- |
| `AgentModules.java` in the parent agent package | Registers `SteamPeerModule` in the agent. |
| `SteamPeerModule.java` | Wires client update/disconnect, Lua event registration and dispatch, and Steam run-loop/shutdown hooks. |
| `SteamPeerRendezvous.java` | Converts server Lua match events into game-connection grants and revocations. |
| `SteamPeerProbe.java`, `SteamPeerExchange.java` | Own the client grant lifecycle, register the Lua events and native API, confirm probe replies, and deliver received payloads to Lua. |
| `SteamPeerTransport.java` | Calls the game's loaded Steamworks `ISteamNetworkingMessages` API through Java's Foreign Function & Memory API. |
| `SteamPeerPayload.java`, `SteamPeerPayloadWorker.java` | Define the payload frame and handle bounded, latest-value sends and filtered receives on a separate Steam channel. |
| `SteamServerPeerProbe.java`, `SteamPeerStreamProbe.java` | Implement the dedicated-server round-trip and position-stream diagnostics. |

JVM settings live in `cloud.apocalipse.pz.agent.config.AgentConfiguration`. The feature defaults to enabled and can be disabled with `-Dapocbr.steamPeer.enabled=false`. `-Dapocbr.steamPeer.streamServerId=<SteamID64>` optionally pins the dedicated server's Steam ID for stream invitations.

## Verify the stage you changed

- **Nearby pairing and transport.** Use two Steam clients with compatible agents on the same server. Look for server pairing, followed by `Nearby peer round trip confirmed` in Java and `Nearby Steam peer ready` in Lua on each client. Those last two logs confirm the probe and Lua route transition. A Steam networking lock-wait assertion during setup is a latency diagnostic. Read the later route state to see whether the probe completed.
- **Nearby movement sync.** Verify that each receiving client gets `player.positionV1` via `OnApocBRSteamPeerMessage` and that an eligible within-square correction reaches the setters in `Apply.lua`. The stock handler logs errors and has no success log for an applied correction. Vanilla movement also runs, so visible motion alone cannot establish Steam delivery.
- **One-client diagnostics.** With the server Lua bridge enabled, use the dedicated console or RCON. `servercommand steampeer <online username>` checks the dedicated server's Steam round trip. `servercommand steampeerstream <online username>` sends an invitation over the game connection, confirms and arms over Steam, then temporarily sends the client's position payloads to the dedicated server. Walk on foot and check the server logs for decoded `player.positionV1` messages and the final count. This exercises client Lua capture and delivery to the server. Use two clients for nearby pairing and client-side application.
- **Integration workflow.** [Steam peer server integration](.github/workflows/steam-peer-server-integration.yml) uses a pinned patches revision and its Maven `server-integration` harness. It defaults to Workshop item `3847446314`. Manually select `checkout` to test Lua from the branch. CI runs without Steam authentication and verifies the mod's console listener and dispatch through Lua. Read `.docs/validation/server-integration.md` in the patches repository before changing or running the harness locally.

The mod's sandbox debug switches independently control discovery, pairing, route, and dedicated probe logs. Agent diagnostics use the `[ApocBR-Agent][SteamPeer]` prefix. See [README.md](README.md) for usage.
