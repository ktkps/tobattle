-- Technical demonstration, not a proposed card or a built-in Java mechanic.
local module = { state = { version = 1, fields = {
    target_charges = { type = "integer", min = 0, max = 1, default = 1 },
    group_charges = { type = "integer", min = 0, max = 1, default = 1 },
    uses = { type = "integer", min = 0, max = 2, default = 0 },
    groups = { type = "integer", min = 0, max = 10, default = 0 },
    reaction_saw_spent = { type = "boolean", default = false }
} } }

module.active = function(context)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, context.source) then
            return object.zone == "board" and object.alive and object.enabled
        end
    end
    return false
end
module.can_boost = function(context)
    return refs.same(context.intent.source, context.source) and context.intent.amount > 0 and context.state.uses < 2
end
module.boost = function(context)
    return { amount = context.intent.amount + 1,
        state_patch = { revision = context.state_revision, set = { uses = context.state.uses + 1 } } }
end
module.can_block = function(context)
    -- Author explicitly chooses A, even though B comes first in the request.
    return refs.same(context.intent.target, context.target) and context.intent.amount > 0
        and context.state.target_charges > 0
end
module.block = function(context)
    return { amount = 0, state_patch = { revision = context.state_revision,
        set = { target_charges = context.state.target_charges - 1 } } }
end
module.can_reduce_group = function(context)
    local eligible = refs.same(context.intent.target, context.target)
        or refs.same(context.intent.target, context.other_target)
    return eligible and context.intent.amount > 0
        and (context.state.group_charges > 0 or context.intent.application_index > 0)
end
module.reduce_group = function(context)
    local amount = context.intent.amount - 2
    if amount < 0 then amount = 0 end
    local result = { amount = amount }
    -- One charge for all eligible targets in this group, explicitly expressed by Lua.
    if context.intent.application_index == 0 then
        result.state_patch = { revision = context.state_revision,
            set = { group_charges = context.state.group_charges - 1 } }
    end
    return result
end
module.own_damage = function(context) return refs.same(context.event.fact.source, context.source) end
module.any = function() return true end
module.reset = function(context)
    return api.state_patch({ revision = context.state_revision, set = { group_charges = 1, uses = 0 } },
        function(result) return api.finish(result) end)
end
module.observe = function(context)
    local saw_spent = context.state.target_charges == 0 and context.state.group_charges == 0
        and context.state.uses == 2
    return api.state_patch({ revision = context.state_revision,
        set = { groups = context.state.groups + 1, reaction_saw_spent = saw_spent } }, function()
        if context.state.groups ~= 0 then return api.finish({ observed = true }) end
        -- This nested request must not reuse charges already spent by the parent group.
        return api.perform("damage", { source = context.source, actor = context.controller,
            targets = { { target = context.other_target, amount = 1 } } }, function(result)
            return api.finish({ nested_damage = result.targets[1].amount })
        end)
    end)
end

module.activate = function(context)
    local declarations = {
        { slot = "limited_boost", action = "damage", stage = "outgoing", active = "active",
          condition = "can_boost", apply = "boost" },
        { slot = "chosen_target", action = "damage", stage = "incoming", active = "active",
          condition = "can_block", apply = "block" },
        { slot = "whole_group", action = "damage", stage = "incoming", active = "active",
          condition = "can_reduce_group", apply = "reduce_group" }
    }
    local function begin()
        return api.subscribe({ slot = "observe", event = "damage_resolved", once = false,
            active = "active", condition = "own_damage", handler = "observe" }, function()
            return api.subscribe({ slot = "reset", event = "prototype_reset", once = false,
                active = "active", condition = "any", handler = "reset" }, function()
                return api.perform("damage", { source = context.source, actor = context.controller, targets = {
                    { target = context.other_target, amount = 5 },
                    { target = context.target, amount = 5 }
                } }, function(result)
                    return api.state_read(function(current)
                        return api.finish({ damage_B = result.targets[1].amount, damage_A = result.targets[2].amount,
                            groups_after_nested = current.state.groups, saw_spent = current.state.reaction_saw_spent })
                    end)
                end)
            end)
        end)
    end
    local function register(index)
        if index > #declarations then return begin() end
        return api.transform(declarations[index], function() return register(index + 1) end)
    end
    return register(1)
end

return module
