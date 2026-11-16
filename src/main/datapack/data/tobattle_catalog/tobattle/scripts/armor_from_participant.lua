return {
    api_version = 4,
    run = function(c)
        local amount = math.floor(c.participant_attributes[c.data["catalog:attribute"]] or 0)
        return api.perform("change_card", {
            target = c.source, property = "armor", operation = "add", value = amount
        }, function(result) return api.finish() end)
    end
}
