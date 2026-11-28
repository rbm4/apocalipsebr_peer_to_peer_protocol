-- A bounded tick queue. Like BPLib's scheduler, unfinished work stays queued.
local Queue = {}
Queue.__index = Queue

local PRESSURE = 16
local CAPACITY = 64
local MAX_UNITS = 8
local BUDGET_MS = 2
local MAX_AGE_MS = 500

function Queue.new()
    return setmetatable({ jobs = {}, keys = {}, head = 1, tail = 0 }, Queue)
end

local function pop(queue)
    local job = queue.jobs[queue.head]
    queue.jobs[queue.head] = nil
    queue.head = queue.head + 1
    if queue.head > queue.tail then queue.head, queue.tail = 1, 0 end
    local key = queue.keys[job.key]
    key.count = key.count - 1
    if key.count == 0 then queue.keys[job.key] = nil end
    return job, key
end

function Queue:push(key, command, payload, sender, onlineId, now)
    local size = self.tail - self.head + 1
    local entry = self.keys[key]
    if entry and size >= PRESSURE then
        -- Supersede older copies already queued for this entity as well.
        entry.coalesce = true
        entry.latest.payload = payload
        entry.latest.received = now
        return
    end
    if size >= CAPACITY then
        pop(self)
        entry = self.keys[key]
    end
    if not entry then
        entry = { count = 0 }
        self.keys[key] = entry
    end
    local job = {
        key = key, command = command, payload = payload,
        sender = sender, onlineId = onlineId, received = now,
    }
    entry.count = entry.count + 1
    entry.latest = job
    self.tail = self.tail + 1
    self.jobs[self.tail] = job
end

function Queue:drain(clock, apply)
    local start = clock()
    local applied = {}
    for _ = 1, MAX_UNITS do
        local now = clock()
        if now < start or now - start >= BUDGET_MS or self.tail == 0 then return end
        local job, entry = pop(self)
        if (not entry.coalesce or entry.latest == job) and not applied[job.key]
                and now >= job.received and now - job.received <= MAX_AGE_MS then
            applied[job.key] = true
            apply(job)
        elseif applied[job.key] and entry.latest == job and now - job.received <= MAX_AGE_MS then
            -- Defer the newest remaining update for an entity already handled this tick.
            self:push(job.key, job.command, job.payload, job.sender, job.onlineId, job.received)
            return
        end
    end
end

return Queue
