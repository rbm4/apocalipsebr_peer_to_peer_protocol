local Debug = {}

function Debug.enabled(option)
    local settings = SandboxVars and SandboxVars.ApocBRSteamPeer
    -- Older saves and early boot can lack the option until sandbox vars are loaded.
    return not settings or settings[option] ~= false
end

function Debug.log(option, message)
    if Debug.enabled(option) then
        print("[ApocBRSteamPeer] " .. message)
    end
end

return Debug
