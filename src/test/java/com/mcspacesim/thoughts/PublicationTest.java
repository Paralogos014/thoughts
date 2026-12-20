package com.mcspacesim.thoughts;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.core.RegistryAccess;
import org.junit.jupiter.api.Test;
import static com.mcspacesim.thoughts.Briefing.*;
import static org.junit.jupiter.api.Assertions.*;

class PublicationTest {
    @Test void fullAndWithdrawnFramesRoundTripSeparately(){
        var people=IntStream.range(0,30).mapToObj(i->new Subject("p"+i,"名".repeat(64),"文".repeat(512))).toList();
        var steps=IntStream.range(0,16).mapToObj(i->new Step("s"+i,"项".repeat(128),
            IntStream.range(0,i).mapToObj(j->"s"+j).toList())).toList();
        var plans=IntStream.range(0,3).mapToObj(i->new Plan("r"+i,"路".repeat(64),"览".repeat(512),steps)).toList();
        var active=new Briefing("a","索引","方案","首选","备选",people,plans);
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            for(var b:List.of(active,Briefing.EMPTY))Thoughts.Publication.CODEC.encode(buf,new Thoughts.Publication(b));
            assertTrue(buf.readableBytes()<192*1024);
            assertEquals(active,Thoughts.Publication.CODEC.decode(buf).value());
            assertEquals(Briefing.EMPTY,Thoughts.Publication.CODEC.decode(buf).value());
            assertFalse(buf.isReadable());
            for(int i=0;i<5;i++)buf.writeUtf("");
            buf.writeByte(31);
            assertThrows(IllegalArgumentException.class,()->Thoughts.Publication.CODEC.decode(buf));
        } finally { buf.release(); }
    }
}
