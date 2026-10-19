return function(context)
    return api.perform("change_card", {
        target = context.target, property = "attack", operation = "add", value = 2
    }, function(result)
        return api.perform("change_card", {
            target = context.target, property = "maximum_health", operation = "add", value = 2
        }, function(result)
            return api.finish(result)
        end)
    end)
end
