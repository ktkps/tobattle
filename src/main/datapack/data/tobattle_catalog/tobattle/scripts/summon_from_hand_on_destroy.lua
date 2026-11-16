return {api_version=4,run=function(c)
    return api.perform("query_cards",{participant=c.actor_ref,zones={"hand"},access="own"},function(query)
        local choices={}
        for _,card in ipairs(query.cards) do
            if card.type=="creature" then
                for _,tag in ipairs(card.tags) do
                    if tag==c.data["catalog:tag"] then choices[#choices+1]=card.ref;break end
                end
            end
        end
        return api.perform("random",{choices=choices},function(chosen)
            if not chosen.selected[1] then return api.finish() end
            return api.perform("move_card",{target=chosen.selected[1],zone="play_area"},function() return api.finish() end)
        end)
    end)
end,conditions={self=function(c) return c.event.card and refs.same(c.event.card.ref,c.source) and c.event.from=="play_area" and c.event.to=="void" end}}
