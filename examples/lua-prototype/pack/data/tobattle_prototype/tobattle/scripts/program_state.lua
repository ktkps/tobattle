-- A technical contract example, not a new card in the supplied decks.
local function source(context)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, context.source) then return object end
    end
end

return {
    state = {
        version = 1,
        fields = {
            count = { type = "integer", min = 0, max = 100, default = 0 },
            last = { type = "ref", kind = "card", nullable = true },
            history = {
                type = "list", max_items = 8, default = {},
                items = { type = "ref", kind = "card" }
            }
        }
    },
    activate = function()
        return api.subscribe({
            slot = "remember_plays", event = "card_play_accepted", once = false,
            active = "active", condition = "accepts", handler = "remember"
        }, function(registration)
            return api.finish(registration)
        end)
    end,
    active = function(context)
        local object = source(context)
        return object ~= nil and object.zone == "board" and object.alive and object.enabled
    end,
    accepts = function(context)
        return context.event.fact.category == "spell"
    end,
    remember = function(context)
        local history = {}
        for _, card in ipairs(context.state.history) do history[#history + 1] = card end
        history[#history + 1] = context.event.fact.card
        return api.state_patch({
            revision = context.state_revision,
            set = {
                count = context.state.count + 1,
                last = context.event.fact.card,
                history = history
            }
        }, function(updated)
            if updated.status == "conflict" then
                -- Do not replay completed actions or silently overwrite the newer state.
                return api.finish(updated)
            end
            return api.state_read(function(current)
                return api.finish({
                    count = current.state.count,
                    revision = current.revision,
                    history_count = #current.state.history,
                    last_kind = refs.kind(current.state.last),
                    same = refs.same(current.state.last, context.event.fact.card)
                })
            end)
        end)
    end
}
