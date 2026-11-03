return {
    run = function(context)
        if context.event.values.participant ~= context.actor
                or context.event.values.step ~= "draw" or context.event.values.edge ~= "before" then return api.finish() end
        return api.perform("change_resource", { resource = "token", token = "tobattle:resolve", operation = "set", value = 3 }, function(result)
            return api.finish()
        end)
    end
}
