# ApocalipseBR Peer-to-Peer Protocol

Experimental Build 42 mod for the ApocalipseBR server. Clients report loaded players every five seconds. The server pairs two clients after reciprocal reports and forwards the introductions through the regular game connection. The Java agent opens the Steam session and checks it every five seconds. The prototype allows one peer per client. Unpatched clients do not advertise a route.

## Setup

Enable `apocalipsebr_peer_to_peer_protocol` on the dedicated server and participating clients, with a compatible ApocalipseBR agent on both. Steam mode is required for the native bridge. The ApocalipseBR launcher provisions the agents. The mod exposes the current route to other client Lua through `ApocBRSteamPeer.getRoute()` (state followed by the authorized peer's Steam ID as a string where available). States are `unavailable`, `connecting`, and `ready`. The mod also exchanges small mod messages over Steam after the route is ready. Vanilla replication remains active.

From the dedicated console or RCON, `servercommand steampeer <online username>` tests the separate client/server Steam channel. The Java agent's server Lua feature must be enabled for that console command.

## Solo sync stream check

Run `servercommand steampeerstream <online username>` in the dedicated console or over RCON. The console command arms the test locally. The invitation and the actual player position stream travel over Steam. Walk around on foot after the client logs that the stream is armed. The server logs decoded commands for ten seconds after the first payload, then prints the count.

The client accepts invitations from the Steam server identity resolved from its current connection. If the native connection cannot resolve it, pin the trusted server's advertised Steam ID at client launch with `-Dapocbr.steamPeer.streamServerId=<SteamID64>`. The mod never needs to pass a destination to `sendLatest`. The test temporarily uses the existing client payload worker and restores the nearby route after expiry.

## Client message API

Call `ApocBRSteamPeer.sendLatest(command, payload)` with a namespaced command and a string payload of at most 384 UTF-8 bytes. It returns `queued`, `no_ready_peer`, `invalid_payload`, or `busy`. Queued means accepted for transmission. New payloads replace unsent ones for the same command, and unreliable messages can be lost.

Subscribe to `Events.OnApocBRSteamPeerMessage` for `(command, payload, senderSteamId, senderOnlineId)`. The agent dispatches this event on the game thread. The player sync mod only queues work in the callback, then processes at most eight entries or about two milliseconds of work on each tick. Under queue pressure, newer updates replace older ones for the same entity.

On-foot player position capture runs at up to 10 Hz. It applies small corrections to already-loaded remote players within the same square. Floor changes, large corrections, vehicle movement and gameplay authority remain on the vanilla path.

## Debug logging

The **ApocalipseBR Peer-to-Peer** sandbox page has independent switches for discovery reports, server pairing, Steam route status, and the dedicated server probe. All four default to enabled. These switches control the mod's Lua logs. Native Java diagnostics are separate.

## Server integration workflow

Pushes to master run the **Steam peer server integration** workflow against Workshop item `3847446314`. Manual runs can select `checkout` to stage local source from the selected revision instead. The workflow uses the patches project's isolated dedicated server harness and fails if the mod doesn't register its Lua listener or if `steampeerstream` reaches Java via the console fallback. The fixture runs without Steam authentication, so it verifies dispatch and reports the Steam requirement without attempting a live peer session.

## Projects

- [ApocalipseBR Zomboid Patches](https://github.com/rbm4/apocalipsebr-zomboid-patches)
- [ZombieBuddy](https://github.com/ApocalipseBr/ZombieBuddy)
- [ApocalipseBR Launcher](https://github.com/rbm4/apocalipse-wow-launcher)

