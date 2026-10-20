return {
    api_version = 1,
    run = function(c)
        if not c.target then return api.finish() end
        local amount = 1
        for _, card in ipairs(c.objects) do
            if refs.same(card.ref, c.hero) then amount = amount + (card.properties["catalog:health_lost"] or 0) end
        end
        return api.perform("damage", {targets = {{target = c.target, amount = amount}}, data = {["catalog:school"] = "magical"}},
            function(hit) return api.finish() end)
    end
}
