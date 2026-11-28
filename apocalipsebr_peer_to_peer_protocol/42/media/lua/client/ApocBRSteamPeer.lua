-- The Java agent owns the Steam API. Lua only reports players loaded by this client.
local events = Events
local command = events.OnApocBRSteamPeerCommand
if not command or not events.OnApocBRSteamPeerReport then return end

local Debug = require "ApocBRSteamPeer/Debug"
local interval, limit = 5000, 64
local lastReport, lastVisible
local state, peer = "unavailable", nil
local streamServer

ApocBRSteamPeer = {}
function ApocBRSteamPeer.getRoute()
    if streamServer then return "ready", streamServer end
    return state, peer
end

function ApocBRSteamPeer.sendLatest(message, payload)
    if ApocBRSteamPeer.getRoute() ~= "ready" or not ApocBRSteamPeerNative then return "no_ready_peer" end
    return ApocBRSteamPeerNative.sendLatest(message, payload)
end

command.Add(function(module, name, senderSteamId)
    if module ~= "ApocBRSteamPeer" then return end
    if name == "serverStreamReady" then
        streamServer = senderSteamId
        Debug.log("DebugDiagnostics", "Sending sync payloads to Steam server for 10 seconds")
    elseif name == "serverStreamClosed" then
        streamServer = nil
        Debug.log("DebugDiagnostics", "Steam server sync stream closed")
    elseif name == "routeConnecting" then
        state, peer = "connecting", senderSteamId
        Debug.log("DebugRoute", "Connecting to Steam peer " .. senderSteamId)
    elseif name == "probeConfirmed" then
        state, peer = "ready", senderSteamId
        Debug.log("DebugRoute", "Nearby Steam peer ready: " .. senderSteamId)
    elseif name == "routeUnavailable" and peer == senderSteamId then
        state, peer = "unavailable", nil
        Debug.log("DebugRoute", "Steam peer unavailable: " .. senderSteamId)
    elseif name == "serverProbeConfirmed" then
        Debug.log("DebugDiagnostics", "Lua confirmed Steam round trip with dedicated server " .. senderSteamId)
    end
end)

events.OnDisconnect.Add(function()
    lastReport, lastVisible, state, peer, streamServer = nil, nil, "unavailable", nil, nil
end)

events.OnTick.Add(function()
    if not isClient() then return end
    local player = getSpecificPlayer(0)
    if not player or player:isDead() or not player:getCurrentSquare() then return end

    local now = getTimestampMs()
    if lastReport and now >= lastReport and now - lastReport < interval then return end
    lastReport = now

    local players = getOnlinePlayers()
    local visible = {}
    for i = 0, players:size() - 1 do
        local other = players:get(i)
        if other and other ~= player and not other:isLocalPlayer() and not other:isDead()
                and other:getCurrentSquare() then
            local id = other:getOnlineID()
            if id ~= -1 then
                local dx, dy = other:getX() - player:getX(), other:getY() - player:getY()
                visible[#visible + 1] = { id = id, distance = dx * dx + dy * dy }
            end
        end
    end

    table.sort(visible, function(a, b)
        if a.distance == b.distance then return a.id < b.id end
        return a.distance < b.distance
    end)

    local ids = {}
    for i = 1, math.min(#visible, limit) do
        ids[i] = tostring(visible[i].id)
    end
    if Debug.enabled("DebugDiscovery") then
        -- Compare in ID order so ordinary movement does not log a change in membership.
        local membership = {}
        for i = 1, #ids do membership[i] = ids[i] end
        table.sort(membership)
        local signature = table.concat(membership, ",")
        if signature ~= lastVisible then
            lastVisible = signature
            Debug.log("DebugDiscovery", "Reporting " .. #ids .. " loaded player(s) for peer discovery")
        end
    else
        lastVisible = nil
    end
    triggerEvent("OnApocBRSteamPeerReport", table.concat(ids, ","))
end)

