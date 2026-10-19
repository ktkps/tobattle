return function(context)
    return api.perform("change_resource", {
        resource = "maximum_energy", operation = "add", value = 1
    }, function(result)
        return api.finish(result)
    end)
end
