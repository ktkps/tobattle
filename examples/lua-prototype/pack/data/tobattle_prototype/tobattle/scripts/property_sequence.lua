-- Technical composition, not a new card in the supplied decks.
local function find(context, reference)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, reference) then return object end
    end
end

local function change(context, target, zone, property, operation, value, next)
    return api.perform("change_property", {
        targets = { target }, scope = { zone = zone, controller = context.controller },
        property = property, operation = operation, value = value, until_event = "battle_end"
    }, next)
end

return {
    active = function(context)
        local source = find(context, context.source)
        return source ~= nil and source.zone == "board" and source.alive and source.enabled
    end,
    contributions = function(context)
        local target = find(context, context.target)
        if target == nil or target.zone ~= "board" or not target.alive then return {} end
        return {{
            slot = "attack_bonus", target = context.target,
            modifiers = {{ property = "attack", operation = "add", value = 3 }}
        }}
    end,
    activate = function(context)
        local steps = {
            { context.target, "board", "attack", "set", 1 },
            { context.target, "board", "attack", "add", 2 },
            { context.cost_target, "hand", "cost", "add", -1 },
            { context.cost_target, "hand", "cost", "add", 1 },
            { context.order_target, "board", "attack", "add", 2 },
            { context.order_target, "board", "attack", "set", 1 },
            { context.order_target, "board", "attack", "add", 3 }
        }
        local function run(index)
            local step = steps[index]
            if step == nil then return api.finish({ changes = #steps }) end
            return change(context, step[1], step[2], step[3], step[4], step[5], function()
                return run(index + 1)
            end)
        end
        return api.provide({
            slot = "attack_bonus", active = "active", evaluate = "contributions"
        }, function()
            -- The grant is settled before this continuation: base 3 -> 6.
            return run(1)
        end)
    end
}
