local Commands = {}
local byName, byCode = {}, {}
local MAX_PAYLOAD = 384

-- Codes are stable across peers and shared by all mods in this Lua environment.
function Commands.register(name, code, schema)
    if type(name) ~= "string" or name == "" or type(code) ~= "string"
            or not string.match(code, "^[A-Za-z]$") then
        return nil, "invalid_command"
    end
    if byName[name] or byCode[code] then return nil, "command_conflict" end

    local hex = require "ApocalipseBR_BPLib_Hex"
    if not hex then return nil, "missing_bplib_hex" end
    local codec, reason = hex.compile(schema)
    if not codec then return nil, reason end
    if codec.size > MAX_PAYLOAD then return nil, "payload_too_large" end
    local command = { name = name, code = code, codec = codec }
    byName[name], byCode[code] = command, command
    return true
end

function Commands.pack(name, body)
    local command = byName[name]
    if not command then return nil, "unknown_command" end
    local payload, reason, field = command.codec.pack(body)
    if not payload then return nil, reason, field end
    return command.code, payload
end

function Commands.unpack(code, payload)
    local command = byCode[code]
    if not command then return nil, "unknown_command" end
    local body, reason = command.codec.unpack(payload)
    if not body then return nil, reason end
    return command.name, body
end

return Commands
