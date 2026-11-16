package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.ClientCardTexts;
import com.ktkps.tobattle.core.*;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import java.util.*;
import java.util.regex.Pattern;

/** The single wrapping/centering layout shared by card paint and inspector hit regions. */
public final class CardTextLayout {
    public record Rect(float x,float y,float width,float height){public boolean contains(double px,double py){return px>=x&&py>=y&&px<x+width&&py<y+height;}}
    public record Block(List<FormattedCharSequence> lines,float scale,float height){}
    public record Copy(Block title,Block description,float descriptionTop,float titleTop){}
    public record KeywordHit(Rect bounds,Battle.Keyword keyword){}
    private record Key(Font font,String name,String description,CardComposition.Layout print,Map<String,String> terms){}
    private static final Map<Key,Copy> CACHE=new LinkedHashMap<>(128,.75f,true);
    private static final Pattern STACK=Pattern.compile("\\{([+-]?\\d+)\\}");
    private CardTextLayout(){}
    public static void clear(){CACHE.clear();}
    public static Copy layout(Font font,Battle.Face face,Battle.Stats stats){
        var type=stats==null?CardDefinition.Type.SPELL:stats.type();var matcher=STACK.matcher(ClientCardTexts.description(face));var description=new StringBuffer();
        int level=stats!=null&&type==CardDefinition.Type.STRUCTURE?stats.level():1;
        while(matcher.find()){long value=Long.parseLong(matcher.group(1))*level;matcher.appendReplacement(description,java.util.regex.Matcher.quoteReplacement((matcher.group(1).startsWith("+")&&value>0?"+":"")+value));}matcher.appendTail(description);
        var terms=new LinkedHashMap<String,String>();for(var keyword:face.keywords())terms.putIfAbsent(ClientCardTexts.keyword(keyword.title(),face),keyword.title());
        var print=CardComposition.layout(face.art());
        var key=new Key(font,ClientCardTexts.name(face),description.toString(),print,Map.copyOf(terms));var cached=CACHE.get(key);if(cached!=null)return cached;
        float available=print.descriptionBottom-print.descriptionTop;
        var title=wrap(font,Component.literal(key.name()).withStyle(print.titleStyle()),print.titleScale,print.titleWidth,print.titleHeight);
        var body=wrap(font,highlight(key.description(),key.terms()),.85f,print.descriptionWidth,available);
        float titleTop=print.titleTop+(print.titleHeight-title.height())/2;
        var copy=new Copy(title,body,print.descriptionTop+(available-body.height())/2,titleTop);
        if(CACHE.size()>=128)CACHE.remove(CACHE.keySet().iterator().next());CACHE.put(key,copy);return copy;
    }
    private static Block wrap(Font font,Component text,float maximum,int width,float height){
        if(text.getString().isBlank()||height<=0)return new Block(List.of(),maximum,0);
        float scale=maximum;List<FormattedCharSequence> lines;
        while(true){lines=font.split(text,Math.max(1,(int)(width/scale)));if(lines.size()*(font.lineHeight+1)*scale<=height||scale<=.6f)break;scale=Math.max(.6f,scale-.025f);}
        int count=Math.min(lines.size(),(int)(height/((font.lineHeight+1)*scale)));
        if(count<lines.size()){
            var clipped=new ArrayList<>(lines.subList(0,count));if(count>0){var last=plain(clipped.get(count-1));String tail=font.getSplitter().plainHeadByWidth(last,Math.max(1,(int)(width/scale)-font.width("…")),text.getStyle());clipped.set(count-1,FormattedCharSequence.forward(tail+"…",text.getStyle()));}lines=clipped;
        }
        return new Block(List.copyOf(lines),scale,count*(font.lineHeight+1)*scale);
    }
    private static String plain(FormattedCharSequence line){var out=new StringBuilder();line.accept((index,style,cp)->{out.appendCodePoint(cp);return true;});return out.toString();}
    /** Color and semantic spans are shared by painting and hit testing, including wrapped phrases. */
    public static Component highlight(String text,Map<String,String> terms){
        var lookup=new LinkedHashMap<String,String>();terms.forEach((term,id)->{if(!term.isBlank())lookup.putIfAbsent(term.toLowerCase(Locale.ROOT),id);});
        if(lookup.isEmpty())return Component.literal(text);
        String alternatives=lookup.keySet().stream().sorted(Comparator.comparingInt(String::length).reversed()).map(Pattern::quote).collect(java.util.stream.Collectors.joining("|"));
        var matcher=Pattern.compile("(?<![\\p{L}\\p{N}_])(?:"+alternatives+")(?![\\p{L}\\p{N}_])",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text);
        var result=Component.empty();int end=0;
        while(matcher.find()){
            result.append(Component.literal(text.substring(end,matcher.start())));
            result.append(Component.literal(matcher.group()).withStyle(Style.EMPTY.withColor(0xE6BC78).withInsertion(lookup.get(matcher.group().toLowerCase(Locale.ROOT)))));end=matcher.end();
        }
        return result.append(Component.literal(text.substring(end)));
    }
    private record Run(int start,int end,String title){}
    public static List<KeywordHit> keywords(Font font,Battle.Face face,Battle.Stats stats){
        var copy=layout(font,face,stats);var body=copy.description();var hits=new ArrayList<KeywordHit>();
        var definitions=new HashMap<String,Battle.Keyword>();for(var keyword:face.keywords())definitions.put(keyword.title(),keyword);
        for(int i=0;i<body.lines().size();i++){
            var line=body.lines().get(i);var text=new StringBuilder();var runs=new ArrayList<Run>();
            line.accept((index,style,cp)->{
                int start=text.length();text.appendCodePoint(cp);String title=style.getInsertion();
                if(title!=null){var prior=runs.isEmpty()?null:runs.getLast();if(prior!=null&&prior.end()==start&&prior.title().equals(title))runs.set(runs.size()-1,new Run(prior.start(),text.length(),title));else runs.add(new Run(start,text.length(),title));}return true;
            });
            float left=72-font.width(line)*body.scale()/2;
            for(var run:runs){var keyword=definitions.get(run.title());if(keyword!=null)hits.add(new KeywordHit(new Rect(left+font.width(text.substring(0,run.start()))*body.scale(),copy.descriptionTop()+i*(font.lineHeight+1)*body.scale(),font.width(text.substring(run.start(),run.end()))*body.scale(),font.lineHeight*body.scale()),keyword));}
        }
        return List.copyOf(hits);
    }
}
