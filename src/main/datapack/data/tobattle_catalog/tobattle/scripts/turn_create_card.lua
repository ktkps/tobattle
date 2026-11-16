return {
    api_version = 4,
    requires = {definitions = {"tobattle_catalog:negotiation_club"}},
    run = function(c)
        if c.actor ~= c.active_player then return api.finish() end
        return api.perform("create_card", {
            definition = c.data["catalog:definition"], zone = "hand"
        }, function(result) return api.finish() end)
    end
}
