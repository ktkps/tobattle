local function source(context)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, context.source) then return object end
    end
end

local function active(context)
    local object = source(context)
    return object ~= nil and object.zone == "board" and object.alive and object.enabled
end

local function accepts(context)
    local owner = source(context).controller
    local fact = context.event.fact
    -- Historical play fact and current execution availability are different things.
    -- This card does not require an additional "execution still pending" condition.
    return not refs.same(context.view.turn_controller, owner)
        and not refs.same(fact.actor, owner)
        and fact.category == "spell"
end

local function react(context)
    return api.perform("reveal", { target = context.source }, function()
        return api.perform("stop_execution", {
            execution = context.event.fact.execution,
            if_unavailable = "skip"
        }, function()
            return api.perform("destroy", {
                target = context.event.fact.card,
                if_unavailable = "skip"
            }, function(result)
                -- No move/cleanup of the secret itself: its board slot remains occupied.
                return api.finish(result)
            end)
        end)
    end)
end

return {
    activate = function()
        return api.subscribe({
            slot = "opponent_spell",
            event = "card_play_accepted",
            once = true,
            active = "active",
            condition = "accepts",
            handler = "react"
        }, function(registration)
            return api.finish(registration)
        end)
    end,
    active = active,
    accepts = accepts,
    react = react
}
