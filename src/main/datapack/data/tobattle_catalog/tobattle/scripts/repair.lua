return {api_version=4,run=function(c)
    if not c.target then return api.finish() end
    for _,card in ipairs(c.objects) do
        if refs.same(card.ref,c.target) then
            local amount=c.data["catalog:amount"]
            if c.data["catalog:full"] then
                amount=card.type=="item" and card.maximum_durability-card.durability or card.maximum_health-card.health
            end
            return api.perform("health_group",{actions={{kind="repair",target=c.target,amount=amount}}},function() return api.finish() end)
        end
    end
    return api.finish()
end}
