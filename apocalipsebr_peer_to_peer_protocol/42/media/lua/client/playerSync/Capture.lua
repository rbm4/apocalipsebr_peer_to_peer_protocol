local INTERVAL_MS = 100
local lastSample

Events.OnDisconnect.Add(function() lastSample = nil end)
Events.OnTick.Add(function()
    local api = ApocBRSteamPeer
    if not isClient() or not api or not api.sendLatest or api.getRoute() ~= "ready" then return end
    local player = getSpecificPlayer(0)
    if not player or player:isDead() or player:getVehicle() or player:isClimbing()
            or not player:getCurrentSquare() then return end

    local now = getTimestampMs()
    if lastSample and now >= lastSample and now - lastSample < INTERVAL_MS then return end
    lastSample = now
    local payload = string.format("%.3f,%.3f,%.3f", player:getX(), player:getY(), player:getZ())
    api.sendLatest("player.positionV1", payload)
end)
