-- Technical platform example; not a proposed card for the supplied decks.
local module = {
    state = { version = 1, fields = {
        properties = { type = "integer", min = 0, max = 100, default = 0 },
        health = { type = "integer", min = 0, max = 100, default = 0 },
        late = { type = "integer", min = 0, max = 100, default = 0 },
        deaths = { type = "integer", min = 0, max = 100, default = 0 }
    } }
}

local function find(context, ref)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, ref) then return object end
    end
end

local function change(context, amount, next)
    return api.perform("change_property", {
        targets = { context.target }, property = "attack", operation = "add", value = amount,
        scope = { zone = "board", controller = context.controller }, until_event = "battle_end"
    }, next)
end

local function increment(context, field)
    local values = {}
    values[field] = context.state[field] + 1
    return api.state_patch({ revision = context.state_revision, set = values }, function(result)
        return api.finish(result)
    end)
end

-- Eligibility is explicitly chosen by the datapack. The state lives until scope_end.
module.retained = function() return true end
module.on_board = function(context)
    local object = find(context, context.source)
    return object ~= nil and object.zone == "board" and object.alive and object.enabled
end
module.target_changed = function(context)
    return refs.same(context.event.fact.target, context.target)
end
module.target_damaged = function(context)
    for _, target in ipairs(context.event.fact.targets) do
        if refs.same(target.target, context.target) and target.amount > 0 then return true end
    end
    return false
end
module.source_died = function(context)
    for _, member in ipairs(context.event.fact.members) do
        if refs.same(member.target, context.source) then return true end
    end
    return false
end
module.remember_property = function(context) return increment(context, "properties") end
module.remember_health = function(context) return increment(context, "health") end
module.remember_late = function(context) return increment(context, "late") end

module.after_damage = function(context)
    return change(context, 2, function()
        -- The properties_changed reaction has already finished at this point.
        return api.subscribe({
            slot = "late_observer", event = "properties_changed", once = false,
            active = "retained", condition = "target_changed", handler = "remember_late"
        }, function()
            return api.state_read(function(current)
                return api.finish({ nested_finished = current.state.properties, late = current.state.late })
            end)
        end)
    end)
end

module.after_death = function(context)
    local last
    for _, member in ipairs(context.event.fact.members) do
        if refs.same(member.target, context.source) then last = member.last_known end
    end
    local current = find(context, context.source)
    return api.state_patch({ revision = context.state_revision, set = { deaths = #context.event.fact.members } }, function()
        -- Old source attack is data from the immutable fact, even though source is now in void.
        return change(context, last.properties.attack, function()
            return api.finish({ before_zone = last.zone, current_zone = current.zone,
                group_size = #context.event.fact.members })
        end)
    end)
end

module.activate = function()
    local subscriptions = {
        { slot = "properties", event = "properties_changed", once = false,
          active = "retained", condition = "target_changed", handler = "remember_property" },
        { slot = "health", event = "health_changed", once = false,
          active = "retained", condition = "target_changed", handler = "remember_health" },
        { slot = "damage", event = "damage_resolved", once = true,
          active = "on_board", condition = "target_damaged", handler = "after_damage" },
        { slot = "own_death", event = "creatures_died", once = true,
          active = "retained", condition = "source_died", handler = "after_death" }
    }
    local function register(index)
        if index > #subscriptions then return api.finish({ ready = true }) end
        return api.subscribe(subscriptions[index], function() return register(index + 1) end)
    end
    return register(1)
end

return module
