return {api_version=2,run=function(c)
 local choices={};for _,card in ipairs(c.objects) do if (card.type=="creature" or card.type=="hero") and card.zone=="play_area" and card.health>0 and card.controller~=c.actor then choices[#choices+1]=card.ref end end;return choices
end}


