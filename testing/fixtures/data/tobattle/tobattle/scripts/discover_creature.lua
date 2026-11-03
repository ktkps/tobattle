return function(context)
    return api.perform("query_definitions", {}, function(query)
        local options = {}
        for _, definition in ipairs(query.definitions) do
            if definition.type == "creature" then options[#options + 1] = definition.ref end
        end
        return api.perform("choose", { options = options, reveal = true, prompt = "Выберите определение существа" }, function(choice)
            if not choice.selected[1] then return api.finish() end
            return api.perform("create_card", { definition = choice.selected[1], zone = "hand" }, function(result)
                return api.finish()
            end)
        end)
    end)
end
