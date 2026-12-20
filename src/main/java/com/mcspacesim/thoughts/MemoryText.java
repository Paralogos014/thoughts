package com.mcspacesim.thoughts;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Local, bounded, literal translations for plain-text map and activity log messages. */
public final class MemoryText {
    private final Map<String,String> phrases = new LinkedHashMap<>();
    public MemoryText(){
        phrases.put(" joined the game"," 加入了游戏");
        phrases.put(" left the game"," 退出了游戏");
        phrases.put(" has made the advancement "," 取得了进度 ");
        phrases.put(" has completed the challenge "," 完成了挑战 ");
        phrases.put(" was slain by "," 被击败，来自 ");
        phrases.put(" fell from a high place"," 从高处坠落");
        phrases.put(" saved the game"," 保存了游戏");
    }
    public static MemoryText load(Path file)throws IOException{
        var dictionary=new MemoryText();
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))return dictionary;
        if(Files.size(file)>65536)throw new IOException();
        var json=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        if(json.size()>128)throw new IOException();
        for(var e:json.entrySet()){
            if(e.getKey().isBlank()||e.getKey().length()>120||!e.getValue().isJsonPrimitive()||
                    !e.getValue().getAsJsonPrimitive().isString()||e.getValue().getAsString().length()>160||
                    e.getValue().getAsString().isBlank())throw new IOException();
            dictionary.phrases.put(e.getKey(),e.getValue().getAsString());
        }
        return dictionary;
    }
    public String translate(String raw) {
        String source=Notebook.cut(raw,512);
        // Never feed one translation through a later replacement. Preserve original phrasing for searches.
        for(var e:phrases.entrySet()){
            int match=source.indexOf(e.getKey());
            if(match<0)continue;
            String translated=source.substring(0,match)+e.getValue()+source.substring(match+e.getKey().length());
            return Notebook.cut(translated,290)+" 〔原文 "+Notebook.cut(source,180)+"〕";
        }
        return source;
    }
}
