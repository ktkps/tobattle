return {api_version=4,run=function(c)
    return api.perform("query_cards",{participant=c.actor_ref,zones={"hand"},access="own"},function(query)
        local function apply(i)
            local card=query.cards[i]
            if not card then return api.finish() end
            if card.type~="spell" then return apply(i+1) end
            return api.perform("change_card",{target=card.ref,property="cost",operation="add",value=-c.data["catalog:amount"]},function() return apply(i+1) end)
        end
        return apply(1)
    end)
end}
