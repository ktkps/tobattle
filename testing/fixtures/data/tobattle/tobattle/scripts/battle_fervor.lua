return function(context)
    return api.perform("modify_card", {
        target = context.target, property = "attack", operation = "add", value = 3, duration = "turn_end"
    }, function(result)
        return api.finish(result)
    end)
end
