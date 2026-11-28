if not isServer() then return end

local Debug = require "ApocBRSteamPeer/Debug"
local module = "ApocBRSteamPeer"
local lease, minInterval, limit = 15000, 4000, 64
local reports, pairsById = {}, {}
local lastSweep

local function grant(player, peer)
    triggerEvent("OnApocBRSteamPeerMatch", player, peer)
end

local function unpair(id, reason)
    local otherId = pairsById[id]
    if not otherId then return end
    pairsById[id], pairsById[otherId] = nil, nil
    Debug.log("DebugPairing", "Revoked peer pair " .. id .. " / " .. otherId .. ": " .. reason)
    local player = getPlayerByOnlineID(id)
    local other = getPlayerByOnlineID(otherId)
    if player then grant(player, false) end
    if other then grant(other, false) end
end

local function isFresh(report, now)
    return report and now >= report.time and now - report.time < lease
        and getPlayerByOnlineID(report.id) == report.player and not report.player:isDead()
end

local function sweep(now)
    if lastSweep and now >= lastSweep and now - lastSweep < 5000 then return end
    lastSweep = now
    for id, report in pairs(reports) do
        if not isFresh(report, now) then
            unpair(id, "report expired or player unavailable")
            reports[id] = nil
        end
    end
end

local function parseVisible(value, selfId)
    if type(value) ~= "string" or #value > 448 then return end
    local ordered, seen = {}, {}
    for token in string.gmatch(value, "[^,]+") do
        if not string.match(token, "^%-?%d+$") then return end
        local id = tonumber(token)
        if not id or id < -32768 or id > 32767 then return end
        if id ~= selfId and id ~= -1 and not seen[id] then
            if #ordered >= limit then return end
            seen[id] = true
            ordered[#ordered + 1] = id
        end
    end
    return ordered, seen
end

local function reportVisibility(commandModule, command, player, args)
    if commandModule ~= module or command ~= "visibilityV1" or not player
            or player:isDead() or type(args) ~= "table" then return end
    local id = player:getOnlineID()
    if id == -1 or getPlayerByOnlineID(id) ~= player then return end
    local now = getTimestampMs()
    sweep(now)
    local previous = reports[id]
    if previous and now - previous.time < minInterval then return end
    local ordered, seen = parseVisible(args.visible, id)
    if not ordered then return end
    reports[id] = { id = id, player = player, seen = seen, time = now }

    local otherId = pairsById[id]
    if otherId then
        local other = reports[otherId]
        if isFresh(other, now) and seen[otherId] and other.seen[id] then
            grant(player, other.player)
            return
        end
        unpair(id, "visibility no longer mutual")
    end

    -- Pairs are exclusive and remain stable while both players keep seeing each other.
    for i = 1, #ordered do
        otherId = ordered[i]
        local other = reports[otherId]
        if not pairsById[otherId] and isFresh(other, now) and other.seen[id] then
            pairsById[id], pairsById[otherId] = otherId, id
            Debug.log("DebugPairing", "Introducing online IDs " .. id .. " / " .. otherId)
            grant(player, other.player)
            grant(other.player, player)
            return
        end
    end
end

if Events.OnApocBRSteamPeerMatch then
    Events.OnClientCommand.Add(reportVisibility)
else
    Debug.log("DebugPairing", "Server pairing hook unavailable")
end

-- Dedicated console / RCON: servercommand steampeer <online username>
local function onServerCommand(metadata)
    if type(metadata) ~= "string" then return end
    local streamName = metadata:match("^steampeerstream%s+(.*)$")
    if streamName or metadata == "steampeerstream" then
        local username = (streamName or ""):match("^%s*(.-)%s*$")
        if Events.OnApocBRSteamPeerStreamProbe then
            Debug.log("DebugDiagnostics", "Dispatching Steam sync stream request for " .. username)
            triggerEvent("OnApocBRSteamPeerStreamProbe", username)
        else
            Debug.log("DebugDiagnostics", "Steam sync stream hook unavailable in the server agent")
        end
        return
    end
    local username = metadata:match("^steampeer%s+(.+)$")
    if not username then return end
    username = username:match("^%s*(.-)%s*$")
    if username == "" then return end
    Debug.log("DebugDiagnostics", "Dispatching dedicated server Steam probe for " .. username)
    triggerEvent("OnApocBRSteamPeerServerProbe", username)
end

local consoleHookRegistered = false
local function registerConsoleHook()
    if consoleHookRegistered then return end
    if Events.OnApocBRServerCommand then
        Events.OnApocBRServerCommand.Add(onServerCommand)
        consoleHookRegistered = true
        Debug.log("DebugDiagnostics", "Server console listener registered (stream hook: "
            .. tostring(Events.OnApocBRSteamPeerStreamProbe ~= nil) .. ")")
    end
end

registerConsoleHook()
Events.OnServerStarted.Add(registerConsoleHook)
