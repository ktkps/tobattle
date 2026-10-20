return {
    api_version = 1,
    run = function(c)
        return api.perform("query_definitions", {}, function(query)
            local pool = {}
            for _, definition in ipairs(query.definitions) do
                if definition.type == "creature" and definition.cost == 5 then pool[#pool + 1] = definition.ref end
            end
            return api.perform("random", {choices = pool, count = 2, replacement = true}, function(random)
                local function summon(index)
                    if not random.selected[index] then return api.finish() end
                    return api.perform("create_card", {definition = random.selected[index], zone = "play_area"},
                        function(created) return summon(index + 1) end)
                end
                return summon(1)
            end)
        end)
    end
}
