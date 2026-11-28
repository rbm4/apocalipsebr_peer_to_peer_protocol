# ApocalipseBR Peer-to-Peer Protocol

Experimental Build 42 mod for the ApocalipseBR server. Clients report loaded players every five seconds. The server pairs two clients after reciprocal reports and forwards the introductions through the regular game connection. The Java agent opens the Steam session and checks it every five seconds. The prototype allows one peer per client. Unpatched clients do not advertise a route.

## Setup

Enable `apocalipsebr_peer_to_peer_protocol` on the dedicated server and participating clients, with a compatible ApocalipseBR agent on both. Steam mode is required for the native bridge. The ApocalipseBR launcher provisions the agents. The mod exposes the current route to other client Lua through `ApocBRSteamPeer.getRoute()` (state followed by the authorized peer's Steam ID as a string where available). States are `unavailable`, `connecting`, and `ready`. The mod handles discovery and probe messages. It does not forward arbitrary mod commands or vanilla packets yet.

From the dedicated console or RCON, `servercommand steampeer <online username>` tests the separate client/server Steam channel. The Java agent's server Lua feature must be enabled for that console command.

## Debug logging

The **ApocalipseBR Peer-to-Peer** sandbox page has independent switches for discovery reports, server pairing, Steam route status, and the dedicated server probe. All four default to enabled. These switches control the mod's Lua logs. Native Java diagnostics are separate.

## Projects

- [ApocalipseBR Zomboid Patches](https://github.com/rbm4/apocalipsebr-zomboid-patches)
- [ZombieBuddy](https://github.com/ApocalipseBr/ZombieBuddy)
- [ApocalipseBR Launcher](https://github.com/rbm4/apocalipse-wow-launcher)

