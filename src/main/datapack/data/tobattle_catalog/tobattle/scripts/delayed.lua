return {
    api_version=4,
    state = { serial = { type = "integer", default = 0 } },
    run = function(context)
        if not context.target then return api.finish() end
        local amount = context.data["catalog:amount"]
        return api.perform("damage", { targets = { { target = context.target, amount = amount } }, data = {["catalog:school"] = "magical", ["tobattle:visual"] = {kind = "projectile", color = 10279679}} }, function(hit)
            return api.perform("read_state", {}, function(state)
                local serial = state.values.serial + 1
                return api.perform("write_state", { revision = state.revision, set = { serial = serial } }, function(written)
                    return api.perform("subscribe", { key = "delayed/" .. serial, event = "turn_step", handler = "later", condition = "opponent_end",
                    card_bound = false, once = true, parameters = { ["tobattle:target"] = context.target, ["catalog:amount"] = amount } }, function(subscription)
                        return api.finish()
                    end)
                end)
            end)
        end)
    end,
    conditions = {
        opponent_end = function(context)
            return context.event.values.participant ~= context.actor and context.event.values.step == "end_effects"
                    and context.event.values.edge == "after"
        end
    },
    handlers = {
        later = function(context)
            return api.perform("damage", { targets = { { target = context.data["tobattle:target"], amount = context.data["catalog:amount"] } }, data = {["catalog:school"] = "magical", ["tobattle:visual"] = {kind = "projectile", color = 10279679}} }, function(hit)
                return api.finish()
            end)
        end
    }
}
