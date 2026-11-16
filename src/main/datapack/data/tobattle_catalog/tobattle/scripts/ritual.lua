return {api_version=4,run=function(c)
    return api.perform("change_resource",{resource="energy_cap",operation="set",value=math.max(c.resources.energy_cap,c.data["catalog:energy"])},function()
        return api.perform("change_resource",{resource="maximum_energy",operation="set",value=c.data["catalog:energy"]},function()
            return api.perform("change_resource",{resource="energy",operation="set",value=c.data["catalog:energy"]},function()
                return api.perform("query_cards",{participant=c.actor_ref,zones={"discard"},access="own"},function(query)
                    local function move(i)
                        local card=query.cards[i]
                        if not card then return api.perform("shuffle",{zone="draw"},function() return api.finish() end) end
                        return api.perform("move_card",{target=card.ref,zone="draw"},function() return move(i+1) end)
                    end
                    return move(1)
                end)
            end)
        end)
    end)
end}
