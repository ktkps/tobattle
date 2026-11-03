return {api_version=2,continuous_zones={"play_area"},run=function(c)
 local effects={}
 for _,card in ipairs(c.objects) do if card.type=="hero" and card.controller==c.actor and card.health>0 then effects[#effects+1]={key="hero_retaliation",target=card.ref,property="retaliation_allowed",operation="grant",value=true} end end
 return effects
end}
