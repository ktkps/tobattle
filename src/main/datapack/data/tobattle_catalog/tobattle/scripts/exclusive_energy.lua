return {
    api_version = 4,
    run = function(c)
        if c.actor ~= c.active_player then return api.finish() end
        return api.perform("change_resource", {
            resource = "maximum_energy", operation = "add", value = c.data["catalog:amount"]
        }, function(result) return api.finish() end)
    end,
    conditions = {
        other_gain = function(c)
            local intent = c.intent
            if intent.kind ~= "resource" or intent.data.resource ~= "maximum_energy" or not refs.same(intent.target, c.hero) then return false end
            local gain = intent.data.operation == "add" and intent.amount > 0
                or intent.data.operation == "set" and intent.amount > c.resources.maximum_energy
            if not gain then return false end
            return not (intent.source and refs.same(intent.source, c.source) and intent.data.hook == "TURN_END")
        end
    },
    handlers = {block = function(c) return {stop = true} end}
}
