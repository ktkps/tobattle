return {api_version=4,run=function(c)
    return api.perform("query_cards",{participant=c.actor_ref,zones={"draw"},access="own"},function(query)
        local choices={}
        for _,card in ipairs(query.cards) do choices[#choices+1]=card.ref end
        return api.perform("random",{choices=choices},function(chosen)
            if not chosen.selected[1] then return api.finish() end
            local original
            for _,card in ipairs(query.cards) do if refs.same(card.ref,chosen.selected[1]) then original=card end end
            return api.perform("choose",{prompt="@tobattle_catalog.effect.peek.prompt",options={original.ref},minimum=0,maximum=1,reveal=true},function()
                if original.cost>=c.data["catalog:maximum_cost"] then return api.finish() end
                local function copy(i)
                    if i>c.data["catalog:amount"] then return api.finish() end
                    return api.perform("copy_card",{target=original.ref,zone="hand"},function() return copy(i+1) end)
                end
                return copy(1)
            end)
        end)
    end)
end}
