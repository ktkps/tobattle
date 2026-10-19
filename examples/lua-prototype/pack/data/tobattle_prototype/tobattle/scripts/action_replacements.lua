-- Technical example, not a proposed card in the supplied decks.
local module = { state = { version = 1, fields = {
    convert = { type = "integer", min = 0, max = 1, default = 1 },
    redirect = { type = "integer", min = 0, max = 1, default = 1 },
    boost_uses = { type = "integer", min = 0, max = 100, default = 0 },
    damage_groups = { type = "integer", min = 0, max = 100, default = 0 },
    healing_groups = { type = "integer", min = 0, max = 100, default = 0 },
    deaths = { type = "integer", min = 0, max = 100, default = 0 },
    cycle = { type = "boolean", default = false },
    forward = { type = "integer", min = 0, max = 100, default = 0 },
    backward = { type = "integer", min = 0, max = 100, default = 0 }
} } }

module.active = function(context)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, context.source) then
            return object.zone == "board" and object.alive and object.enabled
        end
    end
    return false
end
module.own = function(context) return refs.same(context.intent.source, context.source) end
module.target_A = function(context) return refs.same(context.intent.target, context.target) end
module.target_B = function(context) return refs.same(context.intent.target, context.other_target) end
module.plus_two = function(context) return { amount = context.intent.amount + 2 } end
module.double = function(context)
    return { amount = context.intent.amount * 2, state_patch = { revision = context.state_revision,
        set = { boost_uses = context.state.boost_uses + 1 } } }
end
module.reduce_A = function(context)
    local amount = context.intent.amount - 3
    if amount < 0 then amount = 0 end
    return { amount = amount }
end
module.reduce_B = function(context)
    local amount = context.intent.amount - 4
    if amount < 0 then amount = 0 end
    return { amount = amount }
end
module.can_convert = function(context)
    return module.target_A(context) and context.state.convert > 0 and not context.state.cycle
end
module.convert = function(context)
    return { action = "damage", state_patch = { revision = context.state_revision, set = { convert = 0 } } }
end
module.can_redirect = function(context)
    return module.target_A(context) and context.intent.original_action == "damage" and context.state.redirect > 0
end
module.redirect = function(context)
    return { target = context.other_target, state_patch = { revision = context.state_revision, set = { redirect = 0 } } }
end
module.can_forward = function(context) return context.state.cycle and module.target_A(context) end
module.can_backward = function(context) return context.state.cycle and context.intent.original_action == "heal" end
module.forward = function(context)
    return { action = "damage", state_patch = { revision = context.state_revision,
        set = { forward = context.state.forward + 1 } } }
end
module.backward = function(context)
    return { action = "heal", state_patch = { revision = context.state_revision,
        set = { backward = context.state.backward + 1 } } }
end
module.any = function() return true end
local function count(context, field, increment)
    local values = {}
    values[field] = context.state[field] + increment
    return api.state_patch({ revision = context.state_revision, set = values },
        function(result) return api.finish(result) end)
end
module.on_damage = function(context) return count(context, "damage_groups", 1) end
module.on_healing = function(context) return count(context, "healing_groups", 1) end
module.on_death = function(context) return count(context, "deaths", #context.event.fact.members) end

module.activate = function(context)
    local declarations = {
        { slot = "heal_bonus", action = "heal", stage = "outgoing", active = "active", condition = "own", apply = "plus_two" },
        { slot = "damage_bonus", action = "damage", stage = "outgoing", active = "active", condition = "own", apply = "double" },
        { slot = "convert", action = "heal", stage = "replacement", active = "active", condition = "can_convert", apply = "convert" },
        { slot = "redirect", action = "damage", stage = "replacement", active = "active", condition = "can_redirect", apply = "redirect" },
        { slot = "forward", action = "heal", stage = "replacement", active = "active", condition = "can_forward", apply = "forward" },
        { slot = "backward", action = "damage", stage = "replacement", active = "active", condition = "can_backward", apply = "backward" },
        { slot = "protect_A", action = "damage", stage = "incoming", active = "active", condition = "target_A", apply = "reduce_A" },
        { slot = "protect_B", action = "damage", stage = "incoming", active = "active", condition = "target_B", apply = "reduce_B" }
    }
    local subscriptions = {
        { slot = "damages", event = "damage_resolved", once = false, active = "active", condition = "any", handler = "on_damage" },
        { slot = "healing", event = "healing_resolved", once = false, active = "active", condition = "any", handler = "on_healing" },
        { slot = "deaths", event = "creatures_died", once = false, active = "active", condition = "any", handler = "on_death" }
    }
    local function perform(action, targets, next)
        return api.perform(action, { source = context.source, actor = context.controller, targets = targets }, next)
    end
    local function set(values, next)
        return api.state_read(function(current)
            return api.state_patch({ revision = current.revision, set = values }, next)
        end)
    end
    local function run()
        return perform("heal", { { target = context.target, amount = 5 } }, function(converted)
            return perform("heal", { { target = context.target, amount = 5 } }, function(healed)
                return perform("damage", { { target = context.target, amount = 5 } }, function(redirected)
                    return set({ redirect = 1 }, function()
                        return perform("damage", {
                            { target = context.target, amount = 5 }, { target = context.other_target, amount = 5 }
                        }, function(collided)
                            return set({ cycle = true }, function()
                                return perform("heal", { { target = context.target, amount = 1 } }, function(cycle)
                                    return api.state_read(function(current)
                                        return api.finish({ converted_damage = converted.targets[1].amount,
                                            actual_heal = healed.targets[1].restored, redirected_damage = redirected.targets[1].amount,
                                            redirected_to_B = refs.same(redirected.targets[1].target, context.other_target),
                                            same_target = refs.same(collided.targets[1].target, collided.targets[2].target),
                                            cycle_heal = cycle.targets[1].restored, boosts = current.state.boost_uses,
                                            forward = current.state.forward, backward = current.state.backward,
                                            damage_groups = current.state.damage_groups,
                                            healing_groups = current.state.healing_groups, deaths = current.state.deaths })
                                    end)
                                end)
                            end)
                        end)
                    end)
                end)
            end)
        end)
    end
    local function subscribe(index)
        if index > #subscriptions then return run() end
        return api.subscribe(subscriptions[index], function() return subscribe(index + 1) end)
    end
    local function register(index)
        if index > #declarations then return subscribe(1) end
        return api.transform(declarations[index], function() return register(index + 1) end)
    end
    return register(1)
end

return module
