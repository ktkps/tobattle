-- A technical example, not a card added to the agreed decks.
local module = { state = { version = 1, fields = {
    groups = { type = "integer", min = 0, max = 10, default = 0 },
    deaths = { type = "integer", min = 0, max = 10, default = 0 }
} } }

module.active = function(context)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, context.source) then
            return object.zone == "board" and object.alive and object.enabled
        end
    end
    return false
end
module.outgoing = function(context) return refs.same(context.intent.source, context.source) end
module.small_outgoing = function(context)
    return refs.same(context.intent.source, context.source) and context.intent.base_amount == 3
end
module.incoming = function(context)
    return refs.same(context.intent.target, context.target) or refs.same(context.intent.target, context.other_target)
end
module.plus_two = function(context) return { amount = context.intent.amount + 2 } end
module.double = function(context) return { amount = context.intent.amount * 2 } end
module.reduce = function(context)
    local amount = context.intent.amount - 3
    if amount < 0 then amount = 0 end
    return { amount = amount }
end
module.any = function() return true end
module.remember_damage = function(context)
    return api.state_patch({ revision = context.state_revision, set = { groups = context.state.groups + 1 } },
        function(updated) return api.finish(updated) end)
end
module.remember_deaths = function(context)
    return api.state_patch({ revision = context.state_revision,
        set = { deaths = context.state.deaths + #context.event.fact.members } },
        function(updated) return api.finish(updated) end)
end

local function damage(context, targets, next)
    return api.perform("damage", { source = context.source, actor = context.controller, targets = targets }, next)
end

module.activate = function(context)
    -- Incoming is registered first deliberately; the stage still runs after outgoing.
    local declarations = {
        { slot = "protection", action = "damage", stage = "incoming", active = "active",
          condition = "incoming", apply = "reduce" },
        { slot = "early_bonus", action = "damage", stage = "outgoing", active = "active",
          condition = "small_outgoing", apply = "plus_two" },
        { slot = "later_multiplier", action = "damage", stage = "outgoing", active = "active",
          condition = "outgoing", apply = "double" }
    }
    local function perform()
        return api.subscribe({ slot = "damage_groups", event = "damage_resolved", once = false,
            active = "active", condition = "any", handler = "remember_damage" }, function()
            return api.subscribe({ slot = "death_groups", event = "creatures_died", once = false,
                active = "active", condition = "any", handler = "remember_deaths" }, function()
                return damage(context, { { target = context.target, amount = 5 } }, function(first)
                    return damage(context, {
                        { target = context.target, amount = 3 },
                        { target = context.other_target, amount = 3 }
                    }, function(group)
                        return api.state_read(function(current)
                            return damage(context, { { target = context.target, amount = 5 } }, function(last)
                                return api.finish({ initial_damage = first.targets[1].amount,
                                    mass_damage = group.targets[1].amount, mass_targets = #group.targets,
                                    groups = current.state.groups, deaths = current.state.deaths,
                                    last_status = last.status })
                            end)
                        end)
                    end)
                end)
            end)
        end)
    end
    local function register(index)
        if index > #declarations then return perform() end
        return api.transform(declarations[index], function() return register(index + 1) end)
    end
    return register(1)
end

return module
