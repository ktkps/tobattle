return {
    api_version = 1,
    run = function(c)
        return api.perform("change_resource", {resource = "energy_cap", operation = "set", value = 20}, function(cap)
            return api.perform("change_resource", {resource = "maximum_energy", operation = "set", value = 20}, function(maximum) return api.finish() end)
        end)
    end
}
