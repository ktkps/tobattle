return function(context)
    return api.perform("draw", { count = 2 }, function(draw)
        return api.perform("choose", { options = draw.received, minimum = 1, maximum = 1,
                prompt = "Удешевите одну из взятых карт" }, function(choice)
            if not choice.selected[1] then return api.finish() end
            return api.perform("change_card", { target = choice.selected[1], property = "cost",
                    operation = "add", value = -1 }, function(result)
                return api.finish()
            end)
        end)
    end)
end
