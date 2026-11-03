return {
    api_version = 2,
    run = function(c) return api.finish() end,
    handlers = {
        amplify = function(c)
            if c.intent.kind ~= "damage" or not refs.same(c.intent.actor, c.actor_ref)
                    or c.intent.data.source_type ~= "spell" then return {applies = false} end
            return {amount = c.data["catalog:double"] and c.intent.amount * 2 or c.intent.amount + 1}
        end,
        wear = function(c)
            if c.event.actor ~= c.actor or c.event.card.type ~= "spell" then return api.finish() end
            return api.perform("change_card", {target = c.source, property = "durability", operation = "add", value = -1},
                function(worn) return api.finish() end)
        end
    }
}
