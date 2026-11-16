return {api_version=4,state={used={type="boolean",default=false}},run=function(c)
    return api.perform("read_state",{},function(state)
        if state.values.used then return api.finish() end
        return api.perform("write_state",{revision=state.revision,set={used=true}},function()
            return api.perform("restore_card",{target=c.source,current=c.data["catalog:health"]},function() return api.finish() end)
        end)
    end)
end}
