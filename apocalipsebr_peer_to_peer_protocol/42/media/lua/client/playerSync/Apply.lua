local Queue = require "playerSync/Queue"
local Debug = require "ApocBRSteamPeer/Debug"
local receive = Events.OnApocBRSteamPeerMessage
if not receive then return end

local queue = Queue.new()
local handlers = {}

local function clear()
    queue = Queue.new()
end

local function applyPosition(job)
    local api = ApocBRSteamPeer
    if not api then return end
    local state, peer = api.getRoute()
    if state ~= "ready" or peer ~= job.sender then return end
    local player = getPlayerByOnlineID(job.onlineId)
    if not player or player:isLocalPlayer() or player:isDead() or player:isInvisible()
            or player:getVehicle() or player:isClimbing() then return end

    local sx, sy, sz = string.match(job.payload, "^(%-?%d+%.%d+),(%-?%d+%.%d+),(%-?%d+%.%d+)$")
    local x, y, z = tonumber(sx), tonumber(sy), tonumber(sz)
    if not x or not y or not z then return end
    local square = player:getCurrentSquare()
    local px, py, pz = player:getX(), player:getY(), player:getZ()
    -- Preserve vanilla transitions between squares or floors, collision, and large corrections.
    if not square or math.abs(z - pz) > 0.1 or math.floor(x) ~= square:getX()
            or math.floor(y) ~= square:getY() or math.floor(z) ~= square:getZ()
            or math.floor(px) ~= square:getX() or math.floor(py) ~= square:getY() then return end

    local dx, dy = x - px, y - py
    local distance = math.sqrt(dx * dx + dy * dy)
    if distance < 0.03 or distance > 0.75 then return end
    local scale = math.min(0.35, 0.12 / distance)
    local nextX, nextY = player:getNextX(), player:getNextY()
    local offsetX, offsetY = dx * scale, dy * scale
    local predictionX, predictionY = nextX + offsetX, nextY + offsetY
    if math.floor(predictionX) ~= square:getX() or math.floor(predictionY) ~= square:getY() then return end
    player:setX(px + offsetX)
    player:setY(py + offsetY)
    player:setNextX(predictionX)
    player:setNextY(predictionY)
end

handlers["player.positionV1"] = applyPosition

-- Receive only queues primitive data. No lookup, parsing, or world mutation here.
receive.Add(function(command, payload, sender, onlineId)
    if not handlers[command] then return end
    queue:push(command .. ":" .. onlineId, command, payload, sender, onlineId, getTimestampMs())
end)

Events.OnTick.Add(function()
    queue:drain(getTimestampMs, function(job)
        local ok, err = pcall(handlers[job.command], job)
        if not ok then Debug.log("DebugRoute", "Peer sync job failed: " .. tostring(err)) end
    end)
end)
Events.OnDisconnect.Add(clear)
Events.OnApocBRSteamPeerCommand.Add(function(module, name)
    if module == "ApocBRSteamPeer" and (name == "routeConnecting" or name == "routeUnavailable") then clear() end
end)
