return {api_version=4,run=function(c) return api.finish() end,handlers={double_building=function(c)
 if c.intent.kind~='damage' or not c.intent.source or not refs.same(c.intent.source,c.source) then return {applies=false} end
 for _,card in ipairs(c.objects) do if refs.same(card.ref,c.intent.target) and card.type=="structure" then return {amount=c.intent.amount*2} end end
 return {applies=false}
end}}
