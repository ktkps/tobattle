return {api_version=4,run=function(c)
    if c.actor~=c.active_player then return api.finish() end
    return api.perform("query_cards",{participant=c.actor_ref,zones={"hand"},access="own"},function(query)
        local choices={}
        for _,card in ipairs(query.cards) do if card.type=="creature" then choices[#choices+1]=card.ref end end
        return api.perform("random",{choices=choices,count=c.data["catalog:amount"]},function(chosen)
            local function buff(i)
                local target=chosen.selected[i]
                if not target then return api.finish() end
                return api.perform("change_card",{target=target,property="attack",operation="add",value=c.data["catalog:bonus"]},function()
                    return api.perform("change_card",{target=target,property="maximum_health",operation="add",value=c.data["catalog:bonus"]},function() return buff(i+1) end)
                end)
            end
            return buff(1)
        end)
    end)
end}
